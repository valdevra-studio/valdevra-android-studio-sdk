package com.valdevra.vas.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.valdevra.vas.core.VasdkDisposable
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import com.valdevra.vas.core.runCatchingVasdk

interface VasdkDatabaseMigration {
  val fromVersion: Int
  val toVersion: Int
  fun migrate(db: SQLiteDatabase)
}

/**
 * Independent SQLite database engine with declarative schema DDL, versioned migrations,
 * parameterized queries, and transaction safety.
 */
class VasdkDatabase(
  context: Context,
  name: String,
  version: Int,
  private val onCreateSql: List<String>,
  private val migrations: List<VasdkDatabaseMigration> = emptyList(),
  private val enableWal: Boolean = false,
) : VasdkDisposable {

  private val helper = object : SQLiteOpenHelper(context.applicationContext ?: context, name, null, version) {
    override fun onConfigure(db: SQLiteDatabase) {
      super.onConfigure(db)
      db.setForeignKeyConstraintsEnabled(true)
      if (enableWal) {
        db.enableWriteAheadLogging()
      }
    }

    override fun onCreate(db: SQLiteDatabase) {
      for (sql in onCreateSql) {
        db.execSQL(sql)
      }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
      var current = oldVersion
      while (current < newVersion) {
        val next = migrations.firstOrNull { it.fromVersion == current }
          ?: throw IllegalStateException("No VASDK migration path from v$current to v$newVersion")
        next.migrate(db)
        current = next.toVersion
      }
    }
  }

  private fun requireSafeIdentifier(identifier: String): String {
    require(SAFE_IDENTIFIER_REGEX.matches(identifier)) {
      "Unsafe SQL identifier: '$identifier'"
    }
    return identifier
  }

  fun <T> inTransaction(block: (SQLiteDatabase) -> T): VasdkResult<T> = runCatchingVasdk(
    errorMapper = { VasdkError.Io("Database transaction failed: ${it.message}", cause = it) },
  ) {
    val db = helper.writableDatabase
    db.beginTransaction()
    try {
      val result = block(db)
      db.setTransactionSuccessful()
      result
    } finally {
      db.endTransaction()
    }
  }

  fun execSql(sql: String, bindArgs: Array<Any?> = emptyArray()): VasdkResult<Unit> = inTransaction { db ->
    if (bindArgs.isEmpty()) {
      db.execSQL(sql)
    } else {
      db.execSQL(sql, bindArgs)
    }
  }

  fun insert(table: String, values: ContentValues): VasdkResult<Long> = inTransaction { db ->
    db.insertOrThrow(requireSafeIdentifier(table), null, values)
  }

  fun insertOrReplace(table: String, values: ContentValues): VasdkResult<Long> = inTransaction { db ->
    db.insertWithOnConflict(requireSafeIdentifier(table), null, values, SQLiteDatabase.CONFLICT_REPLACE)
  }

  fun exists(table: String, whereClause: String, whereArgs: Array<String> = emptyArray()): VasdkResult<Boolean> =
    runCatchingVasdk(errorMapper = { VasdkError.Io("Database exists query failed: ${it.message}", cause = it) }) {
      val safeTable = requireSafeIdentifier(table)
      val db = helper.readableDatabase
      db.rawQuery("SELECT 1 FROM $safeTable WHERE $whereClause LIMIT 1", whereArgs).use { cursor ->
        cursor.moveToFirst()
      }
    }

  fun update(
    table: String,
    values: ContentValues,
    whereClause: String?,
    whereArgs: Array<String>? = null,
  ): VasdkResult<Int> = inTransaction { db ->
    db.update(requireSafeIdentifier(table), values, whereClause, whereArgs)
  }

  fun delete(table: String, whereClause: String?, whereArgs: Array<String>? = null): VasdkResult<Int> =
    inTransaction { db ->
      db.delete(requireSafeIdentifier(table), whereClause, whereArgs)
    }

  fun <T> query(
    sql: String,
    args: Array<String> = emptyArray(),
    mapper: (Cursor) -> T,
  ): VasdkResult<List<T>> = runCatchingVasdk(
    errorMapper = { VasdkError.Io("Database query failed: ${it.message}", cause = it) },
  ) {
    val db = helper.readableDatabase
    val results = mutableListOf<T>()
    db.rawQuery(sql, args).use { cursor ->
      while (cursor.moveToNext()) {
        results.add(mapper(cursor))
      }
    }
    results
  }

  fun <T> queryOne(
    sql: String,
    args: Array<String> = emptyArray(),
    mapper: (Cursor) -> T,
  ): VasdkResult<T?> = runCatchingVasdk(
    errorMapper = { VasdkError.Io("Database query failed: ${it.message}", cause = it) },
  ) {
    val db = helper.readableDatabase
    db.rawQuery(sql, args).use { cursor ->
      if (cursor.moveToFirst()) mapper(cursor) else null
    }
  }

  fun count(table: String): VasdkResult<Long> = runCatchingVasdk(
    errorMapper = { VasdkError.Io("Database count failed: ${it.message}", cause = it) },
  ) {
    val safeTable = requireSafeIdentifier(table)
    val db = helper.readableDatabase
    db.rawQuery("SELECT COUNT(*) FROM $safeTable", null).use { cursor ->
      if (cursor.moveToFirst()) cursor.getLong(0) else 0L
    }
  }

  override fun dispose() {
    helper.close()
  }

  private companion object {
    val SAFE_IDENTIFIER_REGEX = Regex("^[A-Za-z_][A-Za-z0-9_]*$")
  }
}
