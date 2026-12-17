package com.angelonmx.soncorder.profiles.di

import com.angelonmx.soncorder.profiles.data.ProfileRepositoryImpl
import com.angelonmx.soncorder.profiles.domain.ProfileRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ProfilesModule {

    @Binds
    @Singleton
    abstract fun bindProfileRepository(impl: ProfileRepositoryImpl): ProfileRepository
}
