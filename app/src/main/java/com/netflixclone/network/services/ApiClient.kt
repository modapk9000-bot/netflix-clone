package com.netflixclone.network.services

import com.netflixclone.BuildConfig
import com.netflixclone.constants.TMDB_BASE_URL
import com.netflixclone.constants.hasValidTmdbApiKey
import com.netflixclone.data_models.FeedItem
import com.netflixclone.data_models.Media
import com.squareup.moshi.Moshi
import com.squareup.moshi.adapters.PolymorphicJsonAdapterFactory
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

object ApiClient {

    private val moshi: Moshi = Moshi.Builder()
        .add(
            PolymorphicJsonAdapterFactory.of(Media::class.java, "media_type")
                .withSubtype(Media.Movie::class.java, "movie")
                .withSubtype(Media.Tv::class.java, "tv")
                .withSubtype(Media.Person::class.java, "person")
        )
        .add(
            PolymorphicJsonAdapterFactory.of(FeedItem::class.java, "type")
                .withSubtype(FeedItem.Header::class.java, "header")
                .withSubtype(FeedItem.HorizontalList::class.java, "horizontal_list")
        )
        .add(KotlinJsonAdapterFactory())
        .build()

    private fun getClient(addApiKey: Boolean): OkHttpClient {
        val builder = OkHttpClient.Builder()
        if (addApiKey && hasValidTmdbApiKey(BuildConfig.API_KEY)) {
            builder.addInterceptor { chain ->
                val originalRequest = chain.request()
                val url = originalRequest.url.newBuilder()
                    .addQueryParameter("api_key", BuildConfig.API_KEY.trim())
                    .build()
                val updatedRequest = originalRequest.newBuilder().url(url).build()
                chain.proceed(updatedRequest)
            }
        }

        try {
            val stethoInterceptorClass =
                Class.forName("com.facebook.stetho.okhttp3.StethoInterceptor")
            val stethoInterceptor =
                stethoInterceptorClass.getConstructor().newInstance() as Interceptor
            builder.addNetworkInterceptor(stethoInterceptor)
        } catch (_: Exception) {
            // Stetho is debug-only; ignore when unavailable
        }
        return builder.build()
    }

    private fun getTmdbClient(): TmdbService {
        val delegate = if (hasValidTmdbApiKey(BuildConfig.API_KEY)) {
            Retrofit.Builder()
                .baseUrl(TMDB_BASE_URL)
                .client(getClient(addApiKey = true))
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(TmdbService::class.java)
        } else {
            null
        }
        return SafeTmdbService(delegate)
    }

    val TMDB: TmdbService = getTmdbClient()
    val Firebase: FirebaseService = StubFirebaseService()
}
