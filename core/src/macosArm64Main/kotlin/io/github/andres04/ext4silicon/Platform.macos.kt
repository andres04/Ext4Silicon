package io.github.andres04.ext4silicon

private class MacOsNativePlatform : Platform {
    override val name: String = "macOS Apple Silicon (Native)"
}

actual fun getPlatform(): Platform = MacOsNativePlatform()
