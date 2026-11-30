package com.example.shared.data.dataSource.remote

import io.ktor.client.engine.darwin.Darwin

actual fun provideHttpClientEngine(): io.ktor.client.engine.HttpClientEngine {
    return Darwin.create()
}