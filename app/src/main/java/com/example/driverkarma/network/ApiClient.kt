package com.example.driverkarma.network

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

object ApiClient {
    // http://10.0.2.2:8000/ is your laptop's localhost, as seen from the emulator.
    // https://group5-f26-seng-71000-backend.vercel.app/ is the Vercel deployment URL
    private const val BASE_URL = "https://group5-f26-seng-71000-backend.vercel.app/"

    val api: ApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }
}