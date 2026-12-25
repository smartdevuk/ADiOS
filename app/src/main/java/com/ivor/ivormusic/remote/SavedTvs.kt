package com.ivor.ivormusic.remote

import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException

/** Only public display data crosses the boundary into the device picker. */
internal data class SavedTv(val identity: String, val name: String, val address: String, val nearby: Boolean)

internal data class TvPairing(val identity: String, val endpoint: Endpoint, val token: String, val name: String) {
    override fun toString() = "TvPairing($name, $endpoint)"

    fun nearby(devices: List<NearbyTv>) = devices.firstOrNull { it.identity == identity }
        ?.let { Endpoint.parse(it.address) }

    fun display(devices: List<NearbyTv>): SavedTv {
        val here = nearby(devices)
        return SavedTv(identity, name, (here ?: endpoint).toString(), here != null)
    }
}

internal fun tvName(input: String, identity: String, previous: String? = null): String =
    input.trim().replace(Regex("\\s+"), " ").take(40).ifEmpty { previous ?: "ADiOS TV ${identity.take(5)}" }

internal interface TvStore {
    fun load(): Map<String, TvPairing>
    fun save(tvs: Map<String, TvPairing>)
}

/** Keep the old no-backup file. Read the single-TV schema until the first successful write. */
internal class SavedTvs(directory: File) : TvStore {
    private val file = AtomicFile(File(directory, "adios-tv-link"))

    override fun load(): Map<String, TvPairing> = try {
        decode(file.readFully().toString(Charsets.UTF_8))
    } catch (_: FileNotFoundException) {
        emptyMap()
    }

    override fun save(tvs: Map<String, TvPairing>) {
        val data = encode(tvs.values).toByteArray(Charsets.UTF_8)
        val out = file.startWrite()
        try {
            out.write(data)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    companion object {
        private val credential = Regex("[A-Za-z0-9_-]{43}")

        fun encode(tvs: Collection<TvPairing>): String {
            val rows = JSONArray()
            for (tv in tvs) {
                rows.put(JSONObject().put("id", tv.identity).put("name", tv.name)
                    .put("address", tv.endpoint.toString()).put("token", tv.token))
            }
            return JSONObject().put("version", 2).put("tvs", rows).toString()
        }

        fun decode(json: String): Map<String, TvPairing> {
            val root = JSONObject(json)
            val rows = if (root.has("tvs")) root.getJSONArray("tvs") else JSONArray().put(root)
            return buildMap {
                for (index in 0 until rows.length()) {
                    val row = rows.optJSONObject(index) ?: continue
                    val id = row.optString("id")
                    val token = row.optString("token")
                    val address = Endpoint.parse(row.optString("address")) ?: continue
                    if (!credential.matches(id) || !credential.matches(token)) continue
                    put(id, TvPairing(id, address, token, tvName(row.optString("name"), id)))
                }
            }
        }
    }
}
