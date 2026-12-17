package com.valdevra.vas.ai

import com.valdevra.vas.concurrency.VasdkTaskToken
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult

enum class VasdkAiRole { SYSTEM, USER, ASSISTANT, TOOL }

sealed interface VasdkAiPart {
  data class Text(val value: String) : VasdkAiPart
  data class BinaryAttachment(val mimeType: String, val data: ByteArray, val name: String? = null) : VasdkAiPart {
    override fun equals(other: Any?): Boolean {
      if (this === other) return true
      if (other !is BinaryAttachment) return false
      return mimeType == other.mimeType && data.contentEquals(other.data) && name == other.name
    }

    override fun hashCode(): Int {
      var result = mimeType.hashCode()
      result = 31 * result + data.contentHashCode()
      result = 31 * result + (name?.hashCode() ?: 0)
      return result
    }
  }
  data class ToolCall(val callId: String, val toolName: String, val arguments: Map<String, String>) : VasdkAiPart
  data class ToolResult(val callId: String, val toolName: String, val output: String, val isError: Boolean = false) : VasdkAiPart
}

data class VasdkAiMessage(
  val role: VasdkAiRole,
  val parts: List<VasdkAiPart>,
) {
  val textContent: String
    get() = parts.filterIsInstance<VasdkAiPart.Text>().joinToString("") { it.value }

  companion object {
    fun system(text: String) = VasdkAiMessage(VasdkAiRole.SYSTEM, listOf(VasdkAiPart.Text(text)))
    fun user(text: String) = VasdkAiMessage(VasdkAiRole.USER, listOf(VasdkAiPart.Text(text)))
    fun assistant(text: String) = VasdkAiMessage(VasdkAiRole.ASSISTANT, listOf(VasdkAiPart.Text(text)))
  }
}

enum class VasdkSchemaFieldType { STRING, NUMBER, BOOLEAN, OBJECT, ARRAY }

data class VasdkSchemaField(
  val name: String,
  val type: VasdkSchemaFieldType,
  val required: Boolean = true,
  val description: String = "",
)

/**
 * Lightweight structured-output schema specification and pure-Kotlin JSON validation helper.
 */
data class VasdkStructuredSchema(
  val name: String,
  val fields: List<VasdkSchemaField>,
) {
  fun toJsonSchemaString(): String = buildString {
    append("{\"type\":\"object\",\"title\":\"").append(escapeJsonString(name)).append("\",\"properties\":{")
    fields.forEachIndexed { idx, field ->
      if (idx > 0) append(',')
      val t = field.type.name.lowercase()
      append("\"").append(escapeJsonString(field.name)).append("\":{\"type\":\"").append(t).append("\"")
      if (field.description.isNotBlank()) {
        append(",\"description\":\"").append(escapeJsonString(field.description)).append("\"")
      }
      append('}')
    }
    append("},\"required\":[")
    val req = fields.filter { it.required }
    req.forEachIndexed { idx, field ->
      if (idx > 0) append(',')
      append("\"").append(escapeJsonString(field.name)).append("\"")
    }
    append("]}")
  }

  fun validateFlatObjectKeys(rawJson: String): VasdkResult<Unit> {
    val trimmed = rawJson.trim()
    if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
      return VasdkResult.Failure(VasdkError.Validation("Expected JSON object matching schema '$name'"))
    }
    val topLevelEntries = extractTopLevelJsonEntries(trimmed)
      ?: return VasdkResult.Failure(VasdkError.Validation("Malformed JSON object for schema '$name'"))

    for (field in fields.filter { it.required }) {
      val rawValue = topLevelEntries[field.name]
        ?: return VasdkResult.Failure(
          VasdkError.Validation("Missing required field '${field.name}' for schema '$name'", field = field.name),
        )
      if (rawValue == "null") {
        return VasdkResult.Failure(
          VasdkError.Validation("Required field '${field.name}' cannot be null for schema '$name'", field = field.name),
        )
      }
    }

    for (field in fields) {
      val rawValue = topLevelEntries[field.name] ?: continue
      if (rawValue == "null" && !field.required) continue
      if (!matchesFieldType(rawValue, field.type)) {
        return VasdkResult.Failure(
          VasdkError.Validation(
            "Field '${field.name}' expected ${field.type.name} for schema '$name'",
            field = field.name,
          ),
        )
      }
    }
    return VasdkResult.Success(Unit)
  }

  private fun matchesFieldType(rawValue: String, type: VasdkSchemaFieldType): Boolean = when (type) {
    VasdkSchemaFieldType.STRING -> rawValue.length >= 2 && rawValue.first() == '"' && rawValue.last() == '"'
    VasdkSchemaFieldType.NUMBER -> NUMBER_REGEX.matches(rawValue)
    VasdkSchemaFieldType.BOOLEAN -> rawValue == "true" || rawValue == "false"
    VasdkSchemaFieldType.OBJECT -> rawValue.length >= 2 && rawValue.first() == '{' && rawValue.last() == '}'
    VasdkSchemaFieldType.ARRAY -> rawValue.length >= 2 && rawValue.first() == '[' && rawValue.last() == ']'
  }

  private fun escapeJsonString(raw: String): String = buildString(raw.length) {
    for (ch in raw) {
      when (ch) {
        '\\' -> append("\\\\")
        '"' -> append("\\\"")
        '\n' -> append("\\n")
        '\r' -> append("\\r")
        '\t' -> append("\\t")
        else -> append(ch)
      }
    }
  }

  private fun extractTopLevelJsonEntries(json: String): Map<String, String>? {
    val entries = linkedMapOf<String, String>()
    val len = json.length
    var i = 1 // after opening '{'
    fun skipWhitespace() {
      while (i < len && json[i].isWhitespace()) i++
    }
    fun parseStringToken(): String? {
      if (i >= len || json[i] != '"') return null
      val sb = StringBuilder()
      i++
      while (i < len) {
        val c = json[i]
        if (c == '\\') {
          if (i + 1 >= len) return null
          sb.append(json[i + 1])
          i += 2
          continue
        }
        if (c == '"') {
          i++
          return sb.toString()
        }
        sb.append(c)
        i++
      }
      return null
    }
    fun readValueToken(): String? {
      skipWhitespace()
      if (i >= len) return null
      val start = i
      return when (json[i]) {
        '"' -> {
          parseStringToken() ?: return null
          json.substring(start, i)
        }
        '{', '[' -> {
          var objDepth = 0
          var arrDepth = 0
          while (i < len) {
            val ch = json[i]
            if (ch == '"') {
              parseStringToken() ?: return null
              continue
            }
            when (ch) {
              '{' -> objDepth++
              '}' -> {
                objDepth--
                if (objDepth < 0) return null
              }
              '[' -> arrDepth++
              ']' -> {
                arrDepth--
                if (arrDepth < 0) return null
              }
            }
            i++
            if (objDepth == 0 && arrDepth == 0) {
              return json.substring(start, i).trim()
            }
          }
          null
        }
        else -> {
          while (i < len && json[i] != ',' && json[i] != '}' && !json[i].isWhitespace()) {
            i++
          }
          val token = json.substring(start, i).trim()
          if (token.isEmpty()) null else token
        }
      }
    }

    skipWhitespace()
    if (i < len && json[i] == '}') {
      return if (i == len - 1) entries else null
    }

    while (i < len) {
      skipWhitespace()
      val key = parseStringToken() ?: return null
      skipWhitespace()
      if (i >= len || json[i] != ':') return null
      i++
      val rawValue = readValueToken() ?: return null
      entries[key] = rawValue
      skipWhitespace()
      if (i >= len) return null
      when (json[i]) {
        ',' -> {
          i++
          skipWhitespace()
          if (i >= len || json[i] == '}') return null
        }
        '}' -> return if (i == len - 1) entries else null
        else -> return null
      }
    }
    return null
  }

  private companion object {
    val NUMBER_REGEX = Regex("""^-?(?:0|[1-9]\d*)(?:\.\d+)?(?:[eE][+-]?\d+)?$""")
  }
}

data class VasdkAiRequest(
  val modelId: String,
  val messages: List<VasdkAiMessage>,
  val temperature: Float = 0.2f,
  val maxOutputTokens: Int = 1024,
  val tools: List<VasdkToolSpec> = emptyList(),
  val responseSchema: VasdkStructuredSchema? = null,
)

data class VasdkAiUsage(
  val promptTokens: Int = 0,
  val completionTokens: Int = 0,
) {
  val totalTokens: Int get() = promptTokens + completionTokens
}

data class VasdkAiResponse(
  val message: VasdkAiMessage,
  val toolCalls: List<VasdkAiPart.ToolCall> = emptyList(),
  val usage: VasdkAiUsage = VasdkAiUsage(),
  val finishReason: String = "stop",
)

data class VasdkAiStreamChunk(
  val deltaText: String,
  val isFinal: Boolean = false,
)

/**
 * Provider-agnostic AI inference contract owned by VASDK AI.
 * Concrete adapters (cloud REST, on-device NPU, or custom endpoints) implement this without coupling VASDK Core.
 */
interface VasdkAiProvider {
  val providerId: String

  fun generate(
    request: VasdkAiRequest,
    token: VasdkTaskToken = VasdkTaskToken(),
  ): VasdkResult<VasdkAiResponse>

  fun stream(
    request: VasdkAiRequest,
    token: VasdkTaskToken = VasdkTaskToken(),
    onChunk: (VasdkAiStreamChunk) -> Unit,
  ): VasdkResult<VasdkAiResponse> {
    val result = generate(request, token)
    result.onSuccess { resp ->
      onChunk(VasdkAiStreamChunk(resp.message.textContent, isFinal = true))
    }
    return result
  }
}
