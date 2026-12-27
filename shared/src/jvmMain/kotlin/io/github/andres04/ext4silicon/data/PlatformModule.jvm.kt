package io.github.andres04.ext4silicon.data

import io.github.andres04.ext4silicon.data.datasource.ActivityLogStore
import io.github.andres04.ext4silicon.data.datasource.AlpineFileStore
import io.github.andres04.ext4silicon.data.datasource.DiskScanner
import io.github.andres04.ext4silicon.data.datasource.MacActivityLogStore
import io.github.andres04.ext4silicon.data.datasource.MacAlpineFileStore
import io.github.andres04.ext4silicon.data.datasource.MacDiskScanner
import io.github.andres04.ext4silicon.data.datasource.MacMountEngine
import io.github.andres04.ext4silicon.data.datasource.MacPreferencesStore
import io.github.andres04.ext4silicon.data.datasource.MacQemuManager
import io.github.andres04.ext4silicon.data.datasource.MountEngine
import io.github.andres04.ext4silicon.data.datasource.PreferencesStore
import io.github.andres04.ext4silicon.data.datasource.QemuManager
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module

actual val platformModule: Module = module {
    single<AlpineFileStore> { MacAlpineFileStore() }
    single<QemuManager> { MacQemuManager() }
    single<ActivityLogStore> { MacActivityLogStore() }
    single<MountEngine> { MacMountEngine() }
    single<PreferencesStore> { MacPreferencesStore() }
    singleOf(::MacDiskScanner) bind DiskScanner::class
}
