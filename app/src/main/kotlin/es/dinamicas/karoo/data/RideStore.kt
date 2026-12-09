package es.dinamicas.karoo.data

import android.content.Context
import es.dinamicas.karoo.ant.RiderPosition
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** Una fila del registro: segundo de actividad, vuelta y lectura de los pedales. */
data class LogRow(val elapsedS: Int, val lap: Int, val snap: Snapshot)

/** Resumen guardado de una actividad. */
data class RideSummary(
    val id: Long,
    val startMs: Long,
    val endMs: Long,
    val deviceNumber: Int,
    val finished: Boolean,
    val activity: SegmentSummary,
    val laps: List<SegmentSummary>,
)

/**
 * Registro local de cada actividad en la carpeta privada de la app:
 *  - ride_<id>.csv: una fila por segundo grabado.
 *  - ride_<id>.json: resumen de la actividad y de cada vuelta.
 * El registro permite rehacer el análisis aunque falle la subida del FIT.
 */
class RideStore(context: Context) {
    val dir: File = File(context.applicationContext.filesDir, "rides").apply { mkdirs() }

    fun csvFile(id: Long) = File(dir, "ride_$id.csv")
    fun jsonFile(id: Long) = File(dir, "ride_$id.json")

    fun list(): List<RideSummary> =
        dir.listFiles { f -> f.name.startsWith("ride_") && f.name.endsWith(".json") }
            ?.mapNotNull { f -> runCatching { summaryFromJson(JSONObject(f.readText())) }.getOrNull() }
            ?.sortedByDescending { it.startMs }
            ?: emptyList()

    fun load(id: Long): RideSummary? =
        jsonFile(id).takeIf { it.isFile }?.let { runCatching { summaryFromJson(JSONObject(it.readText())) }.getOrNull() }

    fun save(summary: RideSummary) {
        val tmp = File(dir, "ride_${summary.id}.json.tmp")
        tmp.writeText(summaryToJson(summary).toString())
        tmp.renameTo(jsonFile(summary.id))
    }

    fun delete(id: Long) {
        csvFile(id).delete()
        jsonFile(id).delete()
    }

    fun readRows(id: Long): List<LogRow> {
        val f = csvFile(id)
        if (!f.isFile) return emptyList()
        return f.bufferedReader().useLines { lines -> lines.drop(1).mapNotNull { parseRow(it) }.toList() }
    }

    companion object {
        const val HEADER = "t_ms,elapsed_s,lap,power,cadence,balance_r,position,pco_l,pco_r," +
            "pp_l_start,pp_l_end,ppp_l_start,ppp_l_end,pp_r_start,pp_r_end,ppp_r_start,ppp_r_end,te_l,te_r,ps_l,ps_r"

        private fun d(v: Double?) = v?.let { String.format(Locale.US, "%.1f", it) } ?: ""
        private fun i(v: Int?) = v?.toString() ?: ""

        fun formatRow(row: LogRow): String {
            val s = row.snap
            return listOf(
                s.timeMs.toString(), row.elapsedS.toString(), row.lap.toString(),
                i(s.powerW), i(s.cadenceRpm), i(s.balanceRightPct), s.position?.name ?: "",
                i(s.pcoLeftMm), i(s.pcoRightMm),
                d(s.ppLeft?.start), d(s.ppLeft?.end), d(s.pppLeft?.start), d(s.pppLeft?.end),
                d(s.ppRight?.start), d(s.ppRight?.end), d(s.pppRight?.start), d(s.pppRight?.end),
                d(s.teLeft), d(s.teRight), d(s.psLeft), d(s.psRight),
            ).joinToString(",")
        }

        fun parseRow(line: String): LogRow? {
            val c = line.split(",")
            if (c.size < 21) return null
            fun di(k: Int) = c[k].takeIf { it.isNotEmpty() }?.toDoubleOrNull()
            fun ii(k: Int) = c[k].takeIf { it.isNotEmpty() }?.toIntOrNull()
            fun ang(a: Int, b: Int): Angles? {
                val s = di(a) ?: return null
                val e = di(b) ?: return null
                return Angles(s, e)
            }
            val t = c[0].toLongOrNull() ?: return null
            return LogRow(
                elapsedS = ii(1) ?: 0,
                lap = ii(2) ?: 0,
                snap = Snapshot(
                    timeMs = t,
                    powerW = ii(3),
                    cadenceRpm = ii(4),
                    balanceRightPct = ii(5),
                    position = c[6].takeIf { it.isNotEmpty() }?.let { n -> runCatching { RiderPosition.valueOf(n) }.getOrNull() },
                    pcoLeftMm = ii(7),
                    pcoRightMm = ii(8),
                    ppLeft = ang(9, 10),
                    pppLeft = ang(11, 12),
                    ppRight = ang(13, 14),
                    pppRight = ang(15, 16),
                    teLeft = di(17),
                    teRight = di(18),
                    psLeft = di(19),
                    psRight = di(20),
                ),
            )
        }

        private fun JSONObject.putN(k: String, v: Double?) = apply { if (v != null && !v.isNaN()) put(k, v) }
        private fun JSONObject.putN(k: String, v: Int?) = apply { if (v != null) put(k, v) }
        private fun JSONObject.dbl(k: String): Double? = if (has(k)) optDouble(k).takeIf { !it.isNaN() } else null
        private fun JSONObject.int(k: String): Int? = if (has(k)) optInt(k) else null

        private fun anglesJson(a: Angles?): JSONArray? = a?.let { JSONArray().put(it.start).put(it.end) }
        private fun anglesFrom(o: JSONObject, k: String): Angles? =
            o.optJSONArray(k)?.takeIf { it.length() == 2 }?.let { Angles(it.getDouble(0), it.getDouble(1)) }

        private fun histJson(h: IntArray) = JSONArray().apply { h.forEach { put(it) } }
        private fun histFrom(o: JSONObject, k: String): IntArray {
            val a = o.optJSONArray(k) ?: return IntArray(PcoHistogram.BINS)
            return IntArray(PcoHistogram.BINS) { idx -> if (idx < a.length()) a.optInt(idx) else 0 }
        }

        fun segmentToJson(s: SegmentSummary): JSONObject = JSONObject().apply {
            put("recordedS", s.recordedS)
            put("pedalingS", s.pedalingS)
            put("seatedS", s.seatedS)
            put("standingS", s.standingS)
            put("standCount", s.standCount)
            anglesJson(s.ppLeft)?.let { put("ppLeft", it) }
            anglesJson(s.pppLeft)?.let { put("pppLeft", it) }
            anglesJson(s.ppRight)?.let { put("ppRight", it) }
            anglesJson(s.pppRight)?.let { put("pppRight", it) }
            putN("pcoLeft", s.pcoLeft)
            putN("pcoRight", s.pcoRight)
            putN("pcoLeftSd", s.pcoLeftSd)
            putN("pcoRightSd", s.pcoRightSd)
            putN("teLeft", s.teLeft)
            putN("teRight", s.teRight)
            putN("psLeft", s.psLeft)
            putN("psRight", s.psRight)
            putN("avgPower", s.avgPower)
            putN("avgPowerSeated", s.avgPowerSeated)
            putN("avgPowerStanding", s.avgPowerStanding)
            putN("maxPowerSeated", s.maxPowerSeated)
            putN("maxPowerStanding", s.maxPowerStanding)
            putN("avgCadenceSeated", s.avgCadenceSeated)
            putN("avgCadenceStanding", s.avgCadenceStanding)
            put("pcoHistLeft", histJson(s.pcoHistLeft))
            put("pcoHistRight", histJson(s.pcoHistRight))
        }

        fun segmentFromJson(o: JSONObject) = SegmentSummary(
            recordedS = o.optInt("recordedS"),
            pedalingS = o.optInt("pedalingS"),
            seatedS = o.optInt("seatedS"),
            standingS = o.optInt("standingS"),
            standCount = o.optInt("standCount"),
            ppLeft = anglesFrom(o, "ppLeft"),
            pppLeft = anglesFrom(o, "pppLeft"),
            ppRight = anglesFrom(o, "ppRight"),
            pppRight = anglesFrom(o, "pppRight"),
            pcoLeft = o.dbl("pcoLeft"),
            pcoRight = o.dbl("pcoRight"),
            pcoLeftSd = o.dbl("pcoLeftSd"),
            pcoRightSd = o.dbl("pcoRightSd"),
            teLeft = o.dbl("teLeft"),
            teRight = o.dbl("teRight"),
            psLeft = o.dbl("psLeft"),
            psRight = o.dbl("psRight"),
            avgPower = o.dbl("avgPower"),
            avgPowerSeated = o.dbl("avgPowerSeated"),
            avgPowerStanding = o.dbl("avgPowerStanding"),
            maxPowerSeated = o.int("maxPowerSeated"),
            maxPowerStanding = o.int("maxPowerStanding"),
            avgCadenceSeated = o.dbl("avgCadenceSeated"),
            avgCadenceStanding = o.dbl("avgCadenceStanding"),
            pcoHistLeft = histFrom(o, "pcoHistLeft"),
            pcoHistRight = histFrom(o, "pcoHistRight"),
        )

        fun summaryToJson(r: RideSummary): JSONObject = JSONObject().apply {
            put("id", r.id)
            put("startMs", r.startMs)
            put("endMs", r.endMs)
            put("deviceNumber", r.deviceNumber)
            put("finished", r.finished)
            put("activity", segmentToJson(r.activity))
            put("laps", JSONArray().apply { r.laps.forEach { put(segmentToJson(it)) } })
        }

        fun summaryFromJson(o: JSONObject): RideSummary {
            val laps = o.optJSONArray("laps")
            return RideSummary(
                id = o.getLong("id"),
                startMs = o.optLong("startMs"),
                endMs = o.optLong("endMs"),
                deviceNumber = o.optInt("deviceNumber"),
                finished = o.optBoolean("finished"),
                activity = segmentFromJson(o.getJSONObject("activity")),
                laps = if (laps == null) emptyList() else (0 until laps.length()).map { segmentFromJson(laps.getJSONObject(it)) },
            )
        }
    }
}
