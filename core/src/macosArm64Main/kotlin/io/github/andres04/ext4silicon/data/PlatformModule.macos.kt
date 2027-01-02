package io.github.andres04.ext4silicon.data

import io.github.andres04.ext4silicon.data.datasource.ActivityLogStore
import io.github.andres04.ext4silicon.data.datasource.AlpineFileStore
import io.github.andres04.ext4silicon.data.datasource.DiskDiscoveryDataSource
import io.github.andres04.ext4silicon.data.datasource.MountEngine
import io.github.andres04.ext4silicon.data.datasource.NativeActivityLogStore
import io.github.andres04.ext4silicon.data.datasource.NativeAlpineFileStore
import io.github.andres04.ext4silicon.data.datasource.NativeDiskutilDataSource
import io.github.andres04.ext4silicon.data.datasource.NativeMountEngine
import io.github.andres04.ext4silicon.data.datasource.NativePartitionProbeDataSource
import io.github.andres04.ext4silicon.data.datasource.NativePreferencesStore
import io.github.andres04.ext4silicon.data.datasource.NativePrivilegedHelperClient
import io.github.andres04.ext4silicon.data.datasource.NativeQemuManager
import io.github.andres04.ext4silicon.data.datasource.PartitionProbeDataSource
import io.github.andres04.ext4silicon.data.datasource.PreferencesStore
import io.github.andres04.ext4silicon.data.datasource.QemuManager
import org.koin.core.module.Module
import org.koin.dsl.module

actual val platformModule: Module = module {
    single<AlpineFileStore> { NativeAlpineFileStore() }
    single<QemuManager> { NativeQemuManager() }
    single<DiskDiscoveryDataSource> { NativeDiskutilDataSource() }
    single<PartitionProbeDataSource> { NativePartitionProbeDataSource(helper = get()) }
    single<ActivityLogStore> { NativeActivityLogStore() }
    single { NativePrivilegedHelperClient() }
    single<MountEngine> { NativeMountEngine(helper = get()) }
    single<PreferencesStore> { NativePreferencesStore() }
}
