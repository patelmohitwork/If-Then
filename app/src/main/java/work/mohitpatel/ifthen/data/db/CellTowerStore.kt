package work.mohitpatel.ifthen.data.db

import android.content.ContentValues
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

data class CachedTowerCoord(
    val mcc: Int,
    val mnc: Int,
    val area: Int,
    val cid: Long,
    val radio: String,
    val lat: Double,
    val lng: Double,
    val accuracyM: Float
)

class CellTowerStore(private val dbHelper: IfThenDatabaseHelper) {

    fun upsertTower(
        mcc: Int,
        mnc: Int,
        area: Int,
        cid: Long,
        radio: String,
        lat: Double,
        lng: Double,
        accuracyM: Float = 600f
    ) {
        if (mcc <= 0 || cid <= 0) return
        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply {
            put("mcc", mcc)
            put("mnc", mnc)
            put("area", area)
            put("cid", cid)
            put("radio", radio)
            put("lat", lat)
            put("lng", lng)
            put("accuracy_m", accuracyM.toDouble())
            put("updated_at", System.currentTimeMillis())
        }
        db.insertWithOnConflict("cell_towers", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
        pruneIfNeeded(db)
    }

    fun lookupTower(mcc: Int, mnc: Int, area: Int, cid: Long): CachedTowerCoord? {
        val db = dbHelper.readableDatabase
        db.rawQuery(
            "SELECT radio, lat, lng, accuracy_m FROM cell_towers WHERE mcc=? AND mnc=? AND area=? AND cid=? LIMIT 1",
            arrayOf(mcc.toString(), mnc.toString(), area.toString(), cid.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                return CachedTowerCoord(
                    mcc = mcc,
                    mnc = mnc,
                    area = area,
                    cid = cid,
                    radio = c.getString(0),
                    lat = c.getDouble(1),
                    lng = c.getDouble(2),
                    accuracyM = c.getFloat(3)
                )
            }
        }
        return null
    }

    fun count(): Int {
        val db = dbHelper.readableDatabase
        db.rawQuery("SELECT COUNT(*) FROM cell_towers", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    /**
     * Imports standard OpenCelliD CSV rows:
     * radio,mcc,net,area,cell,unit,lon,lat,range,...
     */
    fun importOpenCellIdCsv(stream: InputStream, maxRows: Int = 5000): Int {
        val db = dbHelper.writableDatabase
        var imported = 0
        db.beginTransaction()
        try {
            BufferedReader(InputStreamReader(stream)).use { reader ->
                var line = reader.readLine()
                while (line != null && imported < maxRows) {
                    val parts = line.split(',')
                    if (parts.size >= 8 && !parts[1].equals("mcc", ignoreCase = true)) {
                        val radio = parts[0].trim()
                        val mcc = parts[1].trim().toIntOrNull()
                        val mnc = parts[2].trim().toIntOrNull()
                        val area = parts[3].trim().toIntOrNull()
                        val cid = parts[4].trim().toLongOrNull()
                        val lng = parts[6].trim().toDoubleOrNull()
                        val lat = parts[7].trim().toDoubleOrNull()
                        val range = parts.getOrNull(8)?.trim()?.toFloatOrNull() ?: 800f
                        if (mcc != null && mnc != null && area != null && cid != null && lat != null && lng != null) {
                            val cv = ContentValues().apply {
                                put("mcc", mcc)
                                put("mnc", mnc)
                                put("area", area)
                                put("cid", cid)
                                put("radio", radio)
                                put("lat", lat)
                                put("lng", lng)
                                put("accuracy_m", range.toDouble())
                                put("updated_at", System.currentTimeMillis())
                            }
                            db.insertWithOnConflict("cell_towers", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
                            imported++
                        }
                    }
                    line = reader.readLine()
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        pruneIfNeeded(db)
        return imported
    }

    private fun pruneIfNeeded(db: android.database.sqlite.SQLiteDatabase) {
        db.execSQL(
            """
            DELETE FROM cell_towers WHERE rowid IN (
                SELECT rowid FROM cell_towers ORDER BY updated_at DESC LIMIT -1 OFFSET 5000
            )
            """.trimIndent()
        )
    }
}
