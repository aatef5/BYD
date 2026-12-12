package com.bydassistantng.offline

import androidx.annotation.Keep
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Keep
@EntryPoint
@InstallIn(SingletonComponent::class)
interface OfflineSessionAccess {
    fun offlineSession(): OfflineSession
}
