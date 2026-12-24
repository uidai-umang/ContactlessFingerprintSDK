package app.gov.uidai.face.di

import app.gov.uidai.face.repository.PidAuthRepository
import app.gov.uidai.face.repository.impl.NotConfiguredPidAuthRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Release variant: PID auth fails with PID_AUTH_API_NOT_CONFIGURED until the UIDAI auth API is
 * wired. The debug-only fake does not exist in this source set.
 */
@Module
@InstallIn(SingletonComponent::class)
object PidAuthBindingModule {

    @Provides
    @Singleton
    fun providePidAuthRepository(impl: NotConfiguredPidAuthRepository): PidAuthRepository = impl
}
