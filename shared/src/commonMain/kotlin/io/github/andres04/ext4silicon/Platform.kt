package io.github.andres04.ext4silicon

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
