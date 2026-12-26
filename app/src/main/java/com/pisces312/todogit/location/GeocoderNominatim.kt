package com.pisces312.todogit.location

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import com.pisces312.todogit.BuildConfig
import com.pisces312.todogit.data.entity.Place
import com.pisces312.todogit.location.GeocoderMapbox.Companion.asCoordinates
import javax.inject.Inject

class GeocoderNominatim @Inject constructor() : Geocoder {

    private val client by lazy { OkHttpClient() }

    override suspend fun reverseGeocode(mapPosition: MapPosition): Place? =
            withContext(Dispatchers.IO) {
                val url = "https://nominatim.openstreetmap.org/reverse?format=geocodejson&lat=${mapPosition.latitude}&lon=${mapPosition.longitude}"
                val response = client.newCall(
                        Request.Builder().get().url(url).addHeader(USER_AGENT, UA_VALUE).build()
                ).execute()
                if (response.isSuccessful) {
                    response.body?.string()?.let { jsonToPlace(it) }
                } else {
                    throw IOException("Nominatim HTTP ${response.code}")
                }
            }

    companion object {
        private const val USER_AGENT = "User-Agent"
        private const val UA_VALUE = "${BuildConfig.APPLICATION_ID}/${BuildConfig.VERSION_NAME} (${BuildConfig.FLAVOR}-${BuildConfig.BUILD_TYPE})"

        internal fun jsonToPlace(json: String): Place? =
            Json.parseToJsonElement(json)
                .jsonObject["features"]
                ?.jsonArray
                ?.firstOrNull()
                ?.let { feature ->
                            val geocoding = feature
                                .jsonObject["properties"]!!
                                .jsonObject["geocoding"]!!
                            val geometry = feature.jsonObject["geometry"]!!
                            val coords = geometry.jsonObject["coordinates"]!!.asCoordinates
                            return Place(
                                name = geocoding.jsonObject["name"]?.jsonPrimitive?.content
                                    ?: geocoding.jsonObject["housenumber"]?.jsonPrimitive?.content
                                    ?.let { "$it ${geocoding.jsonObject["street"]?.jsonPrimitive?.content}" },
                                address = geocoding.jsonObject["label"]?.jsonPrimitive?.content,
                                longitude = coords.first,
                                latitude = coords.second,
                            )
                        }
    }
}
