package com.example.poltavalight.data

import android.content.Context
import android.util.Log
import com.example.poltavalight.data.model.AddressRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.BufferedReader
import java.io.InputStreamReader

object AddressRepository {

    private const val TAG = "AddressRepository"
    private var cachedAddresses: List<AddressRecord>? = null

    suspend fun getAddresses(context: Context): List<AddressRecord> = withContext(Dispatchers.IO) {
        cachedAddresses?.let { return@withContext it }

        val list = mutableListOf<AddressRecord>()
        try {
            context.assets.open("addresses.json").use { inputStream ->
                val reader = BufferedReader(InputStreamReader(inputStream, "UTF-8"))
                val sb = StringBuilder()
                var line = reader.readLine()
                while (line != null) {
                    sb.append(line)
                    line = reader.readLine()
                }

                val jsonArray = JSONArray(sb.toString())
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val q = obj.optString("q", "")
                    val addr = obj.optString("addr", "")
                    if (q.isNotEmpty() && addr.isNotEmpty()) {
                        list.add(AddressRecord(queue = q, address = addr))
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading addresses.json: ${e.message}", e)
        }

        cachedAddresses = list
        return@withContext list
    }

    suspend fun searchAddresses(context: Context, query: String, limit: Int = 30): List<AddressRecord> = withContext(Dispatchers.Default) {
        val q = query.trim().lowercase()
        if (q.length < 2) return@withContext emptyList()

        val all = getAddresses(context)
        val matches = mutableListOf<AddressRecord>()

        for (item in all) {
            if (item.address.lowercase().contains(q)) {
                matches.add(item)
                if (matches.size >= limit) break
            }
        }
        return@withContext matches
    }
}
