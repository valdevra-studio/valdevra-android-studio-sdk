package com.valdevra.vas.data

import android.util.Xml
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.StringReader
import java.io.StringWriter

/**
 * Lightweight immutable XML DOM element node used by [VasdkXml].
 */
data class VasdkXmlNode(
  val name: String,
  val attributes: Map<String, String> = emptyMap(),
  val text: String = "",
  val children: List<VasdkXmlNode> = emptyList(),
) {
  fun firstChild(tagName: String): VasdkXmlNode? = children.firstOrNull { it.name == tagName }
  fun childrenNamed(tagName: String): List<VasdkXmlNode> = children.filter { it.name == tagName }
}

/**
 * Native Android XmlPullParser / XmlSerializer codec with zero external XML dependencies
 * and strict DOCTYPE rejection to harden against XXE payloads.
 */
object VasdkXml {

  fun parse(xml: String): VasdkResult<VasdkXmlNode> {
    if (xml.isBlank()) {
      return VasdkResult.Failure(VasdkError.Validation("XML input must not be blank"))
    }
    if (xml.contains("<!DOCTYPE", ignoreCase = true) || xml.contains("<!ENTITY", ignoreCase = true)) {
      return VasdkResult.Failure(VasdkError.Security("XML DOCTYPE/ENTITY declarations are rejected"))
    }
    return try {
      val parser = Xml.newPullParser()
      parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
      parser.setInput(StringReader(xml.trim()))

      data class Frame(
        val name: String,
        val attrs: Map<String, String>,
        val textBuf: StringBuilder = StringBuilder(),
        val kids: MutableList<VasdkXmlNode> = mutableListOf(),
      )

      val stack = ArrayDeque<Frame>()
      var root: VasdkXmlNode? = null
      var event = parser.eventType
      while (event != XmlPullParser.END_DOCUMENT) {
        when (event) {
          XmlPullParser.START_TAG -> {
            val attrs = LinkedHashMap<String, String>(parser.attributeCount)
            for (i in 0 until parser.attributeCount) {
              attrs[parser.getAttributeName(i)] = parser.getAttributeValue(i)
            }
            stack.addLast(Frame(parser.name, attrs))
          }
          XmlPullParser.TEXT -> {
            val top = stack.lastOrNull()
            val txt = parser.text
            if (top != null && txt != null) {
              top.textBuf.append(txt)
            }
          }
          XmlPullParser.END_TAG -> {
            val finished = stack.removeLastOrNull()
              ?: return VasdkResult.Failure(VasdkError.Io(code = "VASDK_SERIALIZATION", message = "Unexpected closing XML tag: ${parser.name}"))
            val node = VasdkXmlNode(
              name = finished.name,
              attributes = finished.attrs,
              text = finished.textBuf.toString().trim(),
              children = finished.kids.toList(),
            )
            val parent = stack.lastOrNull()
            if (parent != null) {
              parent.kids.add(node)
            } else {
              root = node
            }
          }
        }
        event = parser.next()
      }
      val built = root ?: return VasdkResult.Failure(VasdkError.Io(code = "VASDK_SERIALIZATION", message = "No root XML element found"))
      VasdkResult.Success(built)
    } catch (t: Throwable) {
      VasdkResult.Failure(VasdkError.Io(code = "VASDK_SERIALIZATION", message = "XML parse failed: ${t.message}", cause = t))
    }
  }

  fun serialize(node: VasdkXmlNode, pretty: Boolean = false): VasdkResult<String> {
    if (node.name.isBlank()) {
      return VasdkResult.Failure(VasdkError.Validation("XML root element name cannot be blank"))
    }
    return try {
      val writer = StringWriter()
      val serializer = Xml.newSerializer()
      serializer.setOutput(writer)
      if (pretty) {
        runCatching { serializer.setFeature("http://xmlpull.org/v1/doc/features.html#indent-output", true) }
      }
      serializer.startDocument("UTF-8", true)
      fun writeNode(current: VasdkXmlNode) {
        serializer.startTag(null, current.name)
        for ((k, v) in current.attributes) {
          serializer.attribute(null, k, v)
        }
        if (current.text.isNotEmpty()) {
          serializer.text(current.text)
        }
        for (child in current.children) {
          writeNode(child)
        }
        serializer.endTag(null, current.name)
      }
      writeNode(node)
      serializer.endDocument()
      serializer.flush()
      VasdkResult.Success(writer.toString())
    } catch (t: Throwable) {
      VasdkResult.Failure(VasdkError.Io(code = "VASDK_SERIALIZATION", message = "XML serialization failed: ${t.message}", cause = t))
    }
  }
}

class VasdkBinaryWriter internal constructor(private val out: DataOutputStream) {
  fun writeBoolean(value: Boolean) = out.writeBoolean(value)
  fun writeInt(value: Int) = out.writeInt(value)
  fun writeLong(value: Long) = out.writeLong(value)
  fun writeFloat(value: Float) = out.writeFloat(value)
  fun writeDouble(value: Double) = out.writeDouble(value)

  fun writeString(value: String) {
    val bytes = value.toByteArray(Charsets.UTF_8)
    out.writeInt(bytes.size)
    out.write(bytes)
  }

  fun writeNullableString(value: String?) {
    if (value == null) {
      out.writeInt(-1)
    } else {
      writeString(value)
    }
  }

  fun writeBytes(bytes: ByteArray) {
    out.writeInt(bytes.size)
    out.write(bytes)
  }

  fun <T> writeList(items: List<T>, writeItem: VasdkBinaryWriter.(T) -> Unit) {
    out.writeInt(items.size)
    for (item in items) {
      writeItem(item)
    }
  }
}

class VasdkBinaryReader internal constructor(private val input: DataInputStream) {
  fun readBoolean(): Boolean = input.readBoolean()
  fun readInt(): Int = input.readInt()
  fun readLong(): Long = input.readLong()
  fun readFloat(): Float = input.readFloat()
  fun readDouble(): Double = input.readDouble()

  fun readString(): String {
    val len = input.readInt()
    require(len in 0..MAX_FRAME_BYTES) { "Invalid binary string length: $len" }
    val bytes = ByteArray(len)
    input.readFully(bytes)
    return String(bytes, Charsets.UTF_8)
  }

  fun readNullableString(): String? {
    val len = input.readInt()
    if (len == -1) return null
    require(len in 0..MAX_FRAME_BYTES) { "Invalid binary nullable string length: $len" }
    val bytes = ByteArray(len)
    input.readFully(bytes)
    return String(bytes, Charsets.UTF_8)
  }

  fun readBytes(): ByteArray {
    val len = input.readInt()
    require(len in 0..MAX_FRAME_BYTES) { "Invalid binary byte array length: $len" }
    val bytes = ByteArray(len)
    input.readFully(bytes)
    return bytes
  }

  fun <T> readList(readItem: VasdkBinaryReader.() -> T): List<T> {
    val count = input.readInt()
    require(count in 0..MAX_LIST_ITEMS) { "Invalid binary list count: $count" }
    val result = ArrayList<T>(count)
    repeat(count) {
      result.add(readItem())
    }
    return result
  }

  private companion object {
    const val MAX_FRAME_BYTES = 16 * 1024 * 1024
    const val MAX_LIST_ITEMS = 1_000_000
  }
}

/**
 * Compact schema-versioned binary serialization envelope for lightweight zero-reflection persistence & IPC.
 */
class VasdkBinaryCodec(
  val schemaVersion: Int = 1,
) {
  init {
    require(schemaVersion >= 1) { "schemaVersion must be >= 1" }
  }

  fun encode(block: VasdkBinaryWriter.() -> Unit): VasdkResult<ByteArray> {
    return try {
      val bos = ByteArrayOutputStream()
      DataOutputStream(bos).use { dos ->
        dos.writeInt(MAGIC_HEADER)
        dos.writeInt(schemaVersion)
        VasdkBinaryWriter(dos).block()
        dos.flush()
      }
      VasdkResult.Success(bos.toByteArray())
    } catch (t: Throwable) {
      VasdkResult.Failure(VasdkError.Io(code = "VASDK_SERIALIZATION", message = "Binary encode failed: ${t.message}", cause = t))
    }
  }

  fun <T> decode(payload: ByteArray, block: VasdkBinaryReader.(decodedVersion: Int) -> T): VasdkResult<T> {
    if (payload.size < 8) {
      return VasdkResult.Failure(VasdkError.Io(code = "VASDK_SERIALIZATION", message = "Binary payload too short (${payload.size} bytes)"))
    }
    return try {
      DataInputStream(ByteArrayInputStream(payload)).use { dis ->
        val magic = dis.readInt()
        if (magic != MAGIC_HEADER) {
          return VasdkResult.Failure(VasdkError.Io(code = "VASDK_SERIALIZATION", message = "Invalid VASDK binary magic header"))
        }
        val version = dis.readInt()
        if (version < 1 || version > schemaVersion) {
          return VasdkResult.Failure(
            VasdkError.Io(code = "VASDK_SERIALIZATION", message = "Unsupported VASDK binary schema version $version (expected <= $schemaVersion)"),
          )
        }
        val value = VasdkBinaryReader(dis).block(version)
        VasdkResult.Success(value)
      }
    } catch (t: Throwable) {
      VasdkResult.Failure(VasdkError.Io(code = "VASDK_SERIALIZATION", message = "Binary decode failed: ${t.message}", cause = t))
    }
  }

  private companion object {
    const val MAGIC_HEADER = 0x56414631 // "VASDK1"
  }
}
