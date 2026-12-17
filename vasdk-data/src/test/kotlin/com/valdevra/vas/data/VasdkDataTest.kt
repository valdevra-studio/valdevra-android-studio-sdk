package com.valdevra.vas.data

import android.content.ContentValues
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VasdkDataTest {

  @Test
  fun `sqlite database supports create, insert, query, and delete`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = VasdkDatabase(
      context = context,
      name = "test_vasdk.db",
      version = 1,
      onCreateSql = listOf("CREATE TABLE items (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)"),
    )
    try {
      val inserted = db.insert("items", ContentValues().apply { put("name", "alpha") })
      assertTrue(inserted.isSuccess)

      val names = db.query("SELECT name FROM items") { it.getString(0) }.getOrThrow()
      assertEquals(listOf("alpha"), names)

      assertEquals(1L, db.count("items").getOrThrow())
      db.delete("items", "name = ?", arrayOf("alpha"))
      assertEquals(0L, db.count("items").getOrThrow())
    } finally {
      db.dispose()
    }
  }

  @Test
  fun `memory cache evicts expired entries and json round trips`() {
    val cache = VasdkMemoryCache<String, Int>(maxEntries = 4, defaultTtlMs = 5_000L)
    cache.put("k1", 42)
    assertEquals(42, cache.get("k1"))
    cache.put("expired", 99, ttlMs = 1L)
    Thread.sleep(10L)
    assertNull(cache.get("expired"))

    val json = VasdkJson.buildObject { put("sdk", "vasdk") }
    val parsed = VasdkJson.parseObject(json).getOrThrow()
    assertEquals("vasdk", parsed.getString("sdk"))
  }

  @Test
  fun `file store blocks traversal and supports atomic text round trip`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = VasdkFileStore(context, "vasdk_test_files")
    assertTrue(store.writeText("../escape.txt", "bad").isFailure)
    assertTrue(store.writeText("a/../escape.txt", "bad").isFailure)
    assertTrue(store.writeText("backup..json", """{"ver":2}""").isSuccess)
    assertEquals("""{"ver":2}""", store.readText("backup..json").getOrThrow())
    assertTrue(store.delete("backup..json"))
    assertTrue(store.writeText("config/settings.json", """{"ok":true}""").isSuccess)
    assertEquals("""{"ok":true}""", store.readText("config/settings.json").getOrThrow())
    assertTrue(store.delete("config/settings.json"))
  }

  @Test
  fun `disk cache enforces max bytes and pager accumulates pages`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cacheDir = java.io.File(context.cacheDir, "vasdk_disk_cache_test")
    val diskCache = VasdkDiskCache(cacheDir, maxBytes = 10L)
    diskCache.clear()
    diskCache.put("a", ByteArray(6) { 1 })
    Thread.sleep(15L)
    diskCache.put("b", ByteArray(6) { 2 })
    assertTrue(diskCache.currentSizeBytes() <= 10L)
    assertNull(diskCache.get("a"))
    assertEquals(6, diskCache.get("b")?.size)

    val pager = VasdkPager<Int, String>(initialKey = 0) { page ->
      when (page) {
        0 -> com.valdevra.vas.core.VasdkResult.Success(VasdkPage(listOf("r1", "r2"), nextKey = 1))
        else -> com.valdevra.vas.core.VasdkResult.Success(VasdkPage(listOf("r3"), nextKey = null))
      }
    }
    pager.loadNextPage()
    pager.loadNextPage()
    assertEquals(listOf("r1", "r2", "r3"), pager.state.value.items)
    assertEquals(false, pager.state.value.hasMore)
  }

  @Test
  fun `database validates identifiers, supports update and queryOne, and preferences observe disposably`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = VasdkDatabase(
      context = context,
      name = "test_vasdk_phase2.db",
      version = 1,
      onCreateSql = listOf("CREATE TABLE items (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)"),
    )
    try {
      assertTrue(db.count("items; DROP TABLE items").isFailure)
      db.insert("items", ContentValues().apply { put("name", "alpha") })
      val updated = db.update("items", ContentValues().apply { put("name", "beta") }, "name = ?", arrayOf("alpha")).getOrThrow()
      assertEquals(1, updated)
      val one = db.queryOne("SELECT name FROM items WHERE name = ?", arrayOf("beta")) { it.getString(0) }.getOrThrow()
      assertEquals("beta", one)
    } finally {
      db.dispose()
    }

    val prefs = VasdkPreferences(context, "vasdk_prefs_phase2")
    prefs.clear()
    prefs.putLong("ts", 123456789L)
    prefs.putFloat("ratio", 0.25f)
    prefs.putStringSet("roles", setOf("admin", "core"))
    assertEquals(123456789L, prefs.getLong("ts"))
    assertEquals(0.25f, prefs.getFloat("ratio"), 0.0001f)
    assertEquals(setOf("admin", "core"), prefs.getStringSet("roles"))

    val observed = prefs.observeString("env", "dev")
    val updates = mutableListOf<String>()
    val sub = observed.observe { updates.add(it) }
    prefs.putString("env", "prod")
    assertTrue(updates.contains("prod"))
    sub.dispose()
    observed.dispose()
    prefs.putString("env", "staging")
    assertEquals("prod", observed.value)
  }

  @Test
  fun `disk cache avoids URL key collisions and database supports insertOrReplace and exists`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cacheDir = java.io.File(context.cacheDir, "vasdk_disk_cache_collision_test")
    val diskCache = VasdkDiskCache(cacheDir, maxBytes = 4096L)
    diskCache.clear()
    diskCache.put("https://valdevra.dev/a?b=1", "first".toByteArray())
    diskCache.put("https://valdevra.dev/a_b_1", "second".toByteArray())
    assertEquals("first", diskCache.get("https://valdevra.dev/a?b=1")?.toString(Charsets.UTF_8))
    assertEquals("second", diskCache.get("https://valdevra.dev/a_b_1")?.toString(Charsets.UTF_8))

    val db = VasdkDatabase(
      context = context,
      name = "test_vasdk_wal.db",
      version = 1,
      onCreateSql = listOf("CREATE TABLE kv (k TEXT PRIMARY KEY, v TEXT NOT NULL)"),
      enableWal = true,
    )
    try {
      db.insertOrReplace("kv", ContentValues().apply { put("k", "mode"); put("v", "v1") }).getOrThrow()
      db.insertOrReplace("kv", ContentValues().apply { put("k", "mode"); put("v", "v2") }).getOrThrow()
      assertTrue(db.exists("kv", "k = ?", arrayOf("mode")).getOrThrow())
      val v = db.queryOne("SELECT v FROM kv WHERE k = ?", arrayOf("mode")) { it.getString(0) }.getOrThrow()
      assertEquals("v2", v)
    } finally {
      db.dispose()
    }
  }

  @Test
  fun `pager tracks load phases, supports retry on error, and detects empty state`() {
    var shouldFail = true
    val pager = VasdkPager<Int, String>(initialKey = 0) { page ->
      if (shouldFail) {
        com.valdevra.vas.core.VasdkResult.Failure(com.valdevra.vas.core.VasdkError.Network("offline"))
      } else if (page == 0) {
        com.valdevra.vas.core.VasdkResult.Success(VasdkPage(emptyList(), nextKey = null))
      } else {
        com.valdevra.vas.core.VasdkResult.Success(VasdkPage(listOf("x"), nextKey = null))
      }
    }
    assertTrue(pager.loadNextPage().isFailure)
    assertEquals(VasdkLoadPhase.ERROR, pager.state.value.phase)
    assertTrue(pager.state.value.hasError)

    shouldFail = false
    assertTrue(pager.retry().isSuccess)
    assertEquals(VasdkLoadPhase.EMPTY, pager.state.value.phase)
    pager.reset()
    assertEquals(VasdkLoadPhase.IDLE, pager.state.value.phase)

    var refreshFail = false
    var generation = 1
    val refreshPager = VasdkPager<Int, String>(initialKey = 0) {
      if (refreshFail) {
        com.valdevra.vas.core.VasdkResult.Failure(com.valdevra.vas.core.VasdkError.Network("timeout"))
      } else {
        com.valdevra.vas.core.VasdkResult.Success(VasdkPage(listOf("gen$generation"), nextKey = null))
      }
    }
    assertTrue(refreshPager.loadNextPage().isSuccess)
    assertEquals(listOf("gen1"), refreshPager.state.value.items)
    refreshFail = true
    assertTrue(refreshPager.refresh().isFailure)
    assertEquals(listOf("gen1"), refreshPager.state.value.items)
    assertEquals(VasdkLoadPhase.ERROR, refreshPager.state.value.phase)
    assertTrue(!refreshPager.state.value.isRefreshing)

    refreshFail = false
    generation = 2
    assertTrue(refreshPager.refresh().isSuccess)
    assertEquals(listOf("gen2"), refreshPager.state.value.items)
    assertEquals(VasdkLoadPhase.IDLE, refreshPager.state.value.phase)
  }

  @Test
  fun `xml and binary codecs support round trips, XXE rejection, and schema versioning`() {
    val root = VasdkXmlNode(
      name = "config",
      attributes = mapOf("env" to "prod", "version" to "2"),
      children = listOf(
        VasdkXmlNode(name = "endpoint", text = "https://api.valdevra.dev"),
        VasdkXmlNode(name = "retries", text = "3"),
      ),
    )
    val xmlStr = VasdkXml.serialize(root).getOrThrow()
    val parsed = VasdkXml.parse(xmlStr).getOrThrow()
    assertEquals("config", parsed.name)
    assertEquals("prod", parsed.attributes["env"])
    assertEquals("https://api.valdevra.dev", parsed.firstChild("endpoint")?.text)
    assertEquals("3", parsed.firstChild("retries")?.text)

    val xxe = VasdkXml.parse("""<!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><foo>&xxe;</foo>""")
    assertTrue(xxe.isFailure)

    val codec = VasdkBinaryCodec(schemaVersion = 2)
    val bytes = codec.encode {
      writeString("valdevra")
      writeNullableString(null)
      writeNullableString("note")
      writeInt(42)
      writeLong(999L)
      writeFloat(1.5f)
      writeBoolean(true)
      writeBytes(byteArrayOf(1, 2, 3))
      writeList(listOf("a", "b")) { writeString(it) }
    }.getOrThrow()

    val decoded = codec.decode(bytes) { ver ->
      assertEquals(2, ver)
      val name = readString()
      val missing = readNullableString()
      val note = readNullableString()
      val count = readInt()
      val id = readLong()
      val ratio = readFloat()
      val flag = readBoolean()
      val raw = readBytes()
      val list = readList { readString() }
      listOf(name, missing, note, count, id, ratio, flag, raw.size, list)
    }.getOrThrow()
    assertEquals("valdevra", decoded[0])
    assertNull(decoded[1])
    assertEquals("note", decoded[2])
    assertEquals(42, decoded[3])
    assertEquals(999L, decoded[4])
    assertEquals(true, decoded[6])
    assertEquals(3, decoded[7])
    assertEquals(listOf("a", "b"), decoded[8])

    assertTrue(VasdkBinaryCodec(schemaVersion = 1).decode(bytes) { readString() }.isFailure)
    assertTrue(codec.decode(byteArrayOf(0, 1, 2)) { readString() }.isFailure)
  }
}

