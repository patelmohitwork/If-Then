package work.mohitpatel.ifthen.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class IfThenDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS rules (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1,
                cooldown_sec INTEGER NOT NULL DEFAULT 5,
                last_triggered_at INTEGER NOT NULL DEFAULT 0,
                require_trigger_password INTEGER NOT NULL DEFAULT 0,
                conditions_json TEXT NOT NULL,
                actions_json TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS execution_logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                rule_id TEXT NOT NULL,
                rule_name TEXT NOT NULL,
                trigger_summary TEXT NOT NULL,
                actions_summary TEXT NOT NULL,
                success INTEGER NOT NULL,
                detail TEXT NOT NULL,
                executed_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_logs_executed_at ON execution_logs(executed_at DESC)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cell_towers (
                mcc INTEGER NOT NULL,
                mnc INTEGER NOT NULL,
                area INTEGER NOT NULL,
                cid INTEGER NOT NULL,
                radio TEXT NOT NULL,
                lat REAL NOT NULL,
                lng REAL NOT NULL,
                accuracy_m REAL NOT NULL DEFAULT 600.0,
                updated_at INTEGER NOT NULL,
                PRIMARY KEY (mcc, mnc, area, cid)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS rule_variables (
                var_key TEXT PRIMARY KEY,
                var_value TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
        if (oldVersion < 2) {
            runCatching {
                db.execSQL("ALTER TABLE rules ADD COLUMN require_trigger_password INTEGER NOT NULL DEFAULT 0")
            }
        }
    }

    companion object {
        private const val DB_NAME = "ifthen.db"
        private const val DB_VERSION = 3
    }
}
