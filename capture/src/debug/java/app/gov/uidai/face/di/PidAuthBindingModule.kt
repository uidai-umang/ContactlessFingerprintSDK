package app.gov.uidai.face.di

import app.gov.uidai.face.repository.PidAuthRepository
import app.gov.uidai.face.repository.impl.DebugFakePidAuthRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Debug variant: PID auth is faked ([DebugFakePidAuthRepository]). The release source set has a
 * module of the same name that binds NotConfiguredPidAuthRepository.
 */
@Module
@InstallIn(SingletonComponent::class)
object PidAuthBindingModule {

    @Provides
    @Singleton
    fun providePidAuthRepository(impl: DebugFakePidAuthRepository): PidAuthRepository = impl
}
