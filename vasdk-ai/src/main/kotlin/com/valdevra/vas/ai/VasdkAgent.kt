package com.valdevra.vas.ai

import com.valdevra.vas.concurrency.VasdkDispatchers
import com.valdevra.vas.concurrency.VasdkTask
import com.valdevra.vas.concurrency.VasdkTaskScheduler
import com.valdevra.vas.concurrency.VasdkTaskToken
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import java.util.concurrent.ConcurrentHashMap

data class VasdkToolSpec(
  val name: String,
  val description: String,
  val requiredArgs: List<String> = emptyList(),
)

interface VasdkTool {
  val spec: VasdkToolSpec
  fun execute(arguments: Map<String, String>, token: VasdkTaskToken = VasdkTaskToken()): VasdkResult<String>
}

class VasdkToolRegistry {
  private val tools = ConcurrentHashMap<String, VasdkTool>()

  fun register(tool: VasdkTool): VasdkToolRegistry {
    tools[tool.spec.name] = tool
    return this
  }

  fun specs(): List<VasdkToolSpec> = tools.values.map { it.spec }.sortedBy { it.name }

  fun invoke(call: VasdkAiPart.ToolCall, token: VasdkTaskToken = VasdkTaskToken()): VasdkAiPart.ToolResult {
    val tool = tools[call.toolName]
      ?: return VasdkAiPart.ToolResult(call.callId, call.toolName, "Unknown tool '${call.toolName}'", isError = true)
    for (reqArg in tool.spec.requiredArgs) {
      if (!call.arguments.containsKey(reqArg)) {
        return VasdkAiPart.ToolResult(call.callId, call.toolName, "Missing required argument '$reqArg'", isError = true)
      }
    }
    return when (val res = tool.execute(call.arguments, token)) {
      is VasdkResult.Success -> VasdkAiPart.ToolResult(call.callId, call.toolName, res.value, isError = false)
      is VasdkResult.Failure -> VasdkAiPart.ToolResult(call.callId, call.toolName, res.error.message, isError = true)
    }
  }
}

/**
 * Bounded conversation memory preserving system directives and sliding recent turns.
 */
class VasdkAgentMemory(private val maxHistoryMessages: Int = 24) {
  private val messages = mutableListOf<VasdkAiMessage>()

  @Synchronized
  fun append(message: VasdkAiMessage) {
    messages.add(message)
    while (messages.size > maxHistoryMessages) {
      val removeIdx = messages.indexOfFirst { it.role != VasdkAiRole.SYSTEM }
      if (removeIdx >= 0) messages.removeAt(removeIdx) else break
    }
  }

  @Synchronized
  fun snapshot(): List<VasdkAiMessage> = messages.toList()

  @Synchronized
  fun clear() = messages.clear()
}

data class VasdkAgentRunResult(
  val finalText: String,
  val stepsExecuted: Int,
  val totalUsage: VasdkAiUsage,
)

/**
 * Provider-agnostic multi-turn agent orchestrator executing tool-call loops with cancellation and step budgets.
 */
class VasdkAgent(
  private val provider: VasdkAiProvider,
  private val modelId: String,
  private val tools: VasdkToolRegistry = VasdkToolRegistry(),
  private val memory: VasdkAgentMemory = VasdkAgentMemory(),
  private val systemPrompt: String? = null,
  private val maxSteps: Int = 6,
) {
  init {
    if (!systemPrompt.isNullOrBlank()) {
      memory.append(VasdkAiMessage.system(systemPrompt))
    }
  }

  fun run(
    userPrompt: String,
    responseSchema: VasdkStructuredSchema? = null,
    token: VasdkTaskToken = VasdkTaskToken(),
  ): VasdkResult<VasdkAgentRunResult> {
    if (token.isCancelled) return VasdkResult.Failure(VasdkError.Cancelled())
    memory.append(VasdkAiMessage.user(userPrompt))

    var totalPromptTokens = 0
    var totalCompletionTokens = 0

    for (step in 1..maxSteps) {
      if (token.isCancelled) return VasdkResult.Failure(VasdkError.Cancelled())
      val request = VasdkAiRequest(
        modelId = modelId,
        messages = memory.snapshot(),
        tools = tools.specs(),
        responseSchema = responseSchema,
      )
      val respResult = provider.generate(request, token)
      if (respResult is VasdkResult.Failure) return respResult
      val resp = respResult.getOrThrow()

      totalPromptTokens += resp.usage.promptTokens
      totalCompletionTokens += resp.usage.completionTokens
      memory.append(resp.message)

      if (resp.toolCalls.isEmpty()) {
        val text = resp.message.textContent
        if (responseSchema != null) {
          val check = responseSchema.validateFlatObjectKeys(text)
          if (check is VasdkResult.Failure) return check
        }
        return VasdkResult.Success(
          VasdkAgentRunResult(
            finalText = text,
            stepsExecuted = step,
            totalUsage = VasdkAiUsage(totalPromptTokens, totalCompletionTokens),
          ),
        )
      }

      val toolResultParts = resp.toolCalls.map { call ->
        tools.invoke(call, token)
      }
      memory.append(VasdkAiMessage(VasdkAiRole.TOOL, toolResultParts))
    }

    return VasdkResult.Failure(VasdkError.State("VasdkAgent exceeded maxSteps=$maxSteps without terminal response"))
  }

  fun runAsync(
    userPrompt: String,
    responseSchema: VasdkStructuredSchema? = null,
    token: VasdkTaskToken = VasdkTaskToken(),
  ): VasdkTask<VasdkAgentRunResult> = VasdkTaskScheduler.launch(VasdkDispatchers.io, token) {
    run(userPrompt, responseSchema, token).getOrThrow()
  }
}
