package io.github.andres04.ext4silicon.data

import io.github.andres04.ext4silicon.data.network.AlpineApi
import io.github.andres04.ext4silicon.data.repositories.ActivityLogRepositoryImpl
import io.github.andres04.ext4silicon.data.repositories.AlpineRepositoryImpl
import io.github.andres04.ext4silicon.data.repositories.DiskRepositoryImpl
import io.github.andres04.ext4silicon.data.repositories.MountRepositoryImpl
import io.github.andres04.ext4silicon.data.repositories.PreferencesRepositoryImpl
import io.github.andres04.ext4silicon.data.repositories.QemuRepositoryImpl
import io.github.andres04.ext4silicon.domain.repository.ActivityLogRepository
import io.github.andres04.ext4silicon.domain.repository.AlpineRepository
import io.github.andres04.ext4silicon.domain.repository.DiskRepository
import io.github.andres04.ext4silicon.domain.repository.MountRepository
import io.github.andres04.ext4silicon.domain.repository.PreferencesRepository
import io.github.andres04.ext4silicon.domain.repository.QemuRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module

val dataModule = module {
    single {
        HttpClient(CIO) {
            install(HttpTimeout) {
                requestTimeoutMillis = 15 * 60 * 1000L
                connectTimeoutMillis = 20_000L
                socketTimeoutMillis = 60_000L
            }
            followRedirects = true
        }
    }

    single { AlpineApi(get()) }
    singleOf(::AlpineRepositoryImpl) bind AlpineRepository::class
    singleOf(::QemuRepositoryImpl) bind QemuRepository::class
    singleOf(::DiskRepositoryImpl) bind DiskRepository::class
    singleOf(::ActivityLogRepositoryImpl) bind ActivityLogRepository::class
    singleOf(::MountRepositoryImpl) bind MountRepository::class
    singleOf(::PreferencesRepositoryImpl) bind PreferencesRepository::class
}
