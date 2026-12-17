package com.valdevra.vas.ai

import com.valdevra.vas.concurrency.VasdkTaskToken
import com.valdevra.vas.core.VasdkResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VasdkAiTest {

  @Test
  fun `structured schema validates required keys and emits json schema`() {
    val schema = VasdkStructuredSchema(
      name = "DiagnosticSummary",
      fields = listOf(
        VasdkSchemaField("status", VasdkSchemaFieldType.STRING, required = true, description = "Run \"state\""),
        VasdkSchemaField("score", VasdkSchemaFieldType.NUMBER, required = true),
        VasdkSchemaField("ok", VasdkSchemaFieldType.BOOLEAN, required = false),
        VasdkSchemaField("tags", VasdkSchemaFieldType.ARRAY, required = false),
      ),
    )
    val jsonSchema = schema.toJsonSchemaString()
    assertTrue(jsonSchema.contains("\"DiagnosticSummary\""))
    assertTrue(jsonSchema.contains("\"description\":\"Run \\\"state\\\"\""))
    assertTrue(schema.validateFlatObjectKeys("""{"status":"ok","score":99,"ok":true,"tags":["vasdk"]}""").isSuccess)
    assertTrue(schema.validateFlatObjectKeys("""{"status":"ok"}""").isFailure)
    // Reject spoofed value containing key name, nested-only key, type mismatches, null required field, or malformed JSON
    assertTrue(schema.validateFlatObjectKeys("""{"status":"ok","note":"\"score\":99"}""").isFailure)
    assertTrue(schema.validateFlatObjectKeys("""{"status":"ok","nested":{"score":99}}""").isFailure)
    assertTrue(schema.validateFlatObjectKeys("""{"status":"ok","score":"99"}""").isFailure)
    assertTrue(schema.validateFlatObjectKeys("""{"status":"ok","score":99,"ok":"true"}""").isFailure)
    assertTrue(schema.validateFlatObjectKeys("""{"status":"ok","score":null}""").isFailure)
    assertTrue(schema.validateFlatObjectKeys("""{"status":"ok","score":99""").isFailure)

    val a1 = VasdkAiPart.BinaryAttachment("image/png", byteArrayOf(1, 2, 3), "img.png")
    val a2 = VasdkAiPart.BinaryAttachment("image/png", byteArrayOf(1, 2, 3), "img.png")
    assertEquals(a1, a2)
    assertEquals(a1.hashCode(), a2.hashCode())
  }

  @Test
  fun `agent executes multi-turn tool loop and aggregates token usage`() {
    val registry = VasdkToolRegistry().register(
      object : VasdkTool {
        override val spec = VasdkToolSpec("add", "Adds two integers", listOf("a", "b"))
        override fun execute(arguments: Map<String, String>, token: VasdkTaskToken): VasdkResult<String> {
          val a = arguments["a"]!!.toInt()
          val b = arguments["b"]!!.toInt()
          return VasdkResult.Success((a + b).toString())
        }
      },
    )

    val scriptedProvider = object : VasdkAiProvider {
      override val providerId = "local-deterministic-harness"
      private var turn = 0

      override fun generate(request: VasdkAiRequest, token: VasdkTaskToken): VasdkResult<VasdkAiResponse> {
        turn++
        return if (turn == 1) {
          val call = VasdkAiPart.ToolCall("c1", "add", mapOf("a" to "19", "b" to "23"))
          VasdkResult.Success(
            VasdkAiResponse(
              message = VasdkAiMessage(VasdkAiRole.ASSISTANT, listOf(call)),
              toolCalls = listOf(call),
              usage = VasdkAiUsage(10, 5),
            ),
          )
        } else {
          val toolOut = request.messages.last().parts.filterIsInstance<VasdkAiPart.ToolResult>().first().output
          VasdkResult.Success(
            VasdkAiResponse(
              message = VasdkAiMessage.assistant("Sum is $toolOut"),
              usage = VasdkAiUsage(15, 6),
            ),
          )
        }
      }
    }

    val agent = VasdkAgent(
      provider = scriptedProvider,
      modelId = "vasdk-test-model",
      tools = registry,
      systemPrompt = "Compute accurately.",
    )
    val outcome = agent.run("What is 19 + 23?").getOrThrow()
    assertEquals("Sum is 42", outcome.finalText)
    assertEquals(2, outcome.stepsExecuted)
    assertEquals(36, outcome.totalUsage.totalTokens)
  }
}
