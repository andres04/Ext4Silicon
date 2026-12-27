package io.github.andres04.ext4silicon.navigation

import kotlinx.serialization.Serializable

sealed interface Destination {
    @Serializable
    data object Detection : Destination
}
