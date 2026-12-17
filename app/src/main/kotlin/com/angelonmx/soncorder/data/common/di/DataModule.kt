package com.angelonmx.soncorder.data.common.di

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import com.angelonmx.soncorder.data.settings.UserSettingsRepositoryImpl
import com.angelonmx.soncorder.di.Dispatcher
import com.angelonmx.soncorder.di.Scope
import com.angelonmx.soncorder.domain.recorder.AudioRecorderFactoryImpl
import com.angelonmx.soncorder.domain.recorder.OutputFileFactoryImpl
import com.angelonmx.soncorder.domain.recorder.RecordingNotificationsManagerImpl
import com.angelonmx.soncorder.domain.recorder.StopwatchWrapper
import com.angelonmx.soncorder.domain.recorder.UnitedSystemEventObserver
import com.angelonmx.soncorder.recorder.domain.events.SystemEventObserver
import com.angelonmx.soncorder.recorder.domain.recorder.AudioRecorderFactory
import com.angelonmx.soncorder.recorder.domain.recorder.OutputFileFactory
import com.angelonmx.soncorder.recorder.domain.recorder.RecordingNotificationsManager
import com.angelonmx.soncorder.recorder.domain.recorder.Stopwatch
import com.angelonmx.soncorder.recorder.domain.settings.UserSettingsReadRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
class DataModule {

    @Singleton
    @Provides
    @Dispatcher.Default
    fun providesCpuDispatcher(): CoroutineDispatcher = Dispatchers.Default

    @Singleton
    @Provides
    @Dispatcher.Main
    fun provideMainDispatcher(): CoroutineDispatcher = Dispatchers.Main

    @Singleton
    @Provides
    @Scope.App
    fun provideAppScope(): CoroutineScope = MainScope()

    @Provides
    @Singleton
    fun providePref(
        @ApplicationContext context: Context,
    ): SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)


}

@Module
@InstallIn(SingletonComponent::class)
interface SettingsModule {

    @Singleton
    @Binds
    fun bindUserSettings(impl: UserSettingsRepositoryImpl): UserSettingsReadRepository

}

@Module
@InstallIn(SingletonComponent::class)
interface RecorderModuleBinds {

    @Binds
    @Singleton
    fun bindRecorderFactory(factory: AudioRecorderFactoryImpl): AudioRecorderFactory

    @Binds
    @Singleton
    fun bindEventObserver(observer: UnitedSystemEventObserver): SystemEventObserver

    @Binds
    @Singleton
    fun bindOutputFileFactory(factory: OutputFileFactoryImpl): OutputFileFactory

    @Binds
    @Singleton
    fun bindStopwatch(stopwatch: StopwatchWrapper): Stopwatch
    // todo maybe remove and implement my own kotlin stopwatch or use other library

    @Binds
    @Singleton
    fun bindNotificationManager(manager: RecordingNotificationsManagerImpl): RecordingNotificationsManager

}
