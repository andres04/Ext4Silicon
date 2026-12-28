package io.github.andres04.ext4silicon.data

import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineDispatcher

expect fun createPlatformHttpClient(): HttpClient
expect val ioDispatcher: CoroutineDispatcher
