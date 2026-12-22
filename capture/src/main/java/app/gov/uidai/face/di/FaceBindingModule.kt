package app.gov.uidai.face.di

import app.gov.uidai.face.config.FaceAuthEnvironmentConfig
import app.gov.uidai.face.log.FaceAuthLog
import app.gov.uidai.face.log.LogcatFaceAuthLog
import app.gov.uidai.face.repository.AuaApprovalRepository
import app.gov.uidai.face.repository.PidAuthRepository
import app.gov.uidai.face.repository.impl.LocalAuaApprovalRepository
import app.gov.uidai.face.repository.impl.NotConfiguredPidAuthRepository
import app.gov.uidai.face.sdk.FaceAuthSdk
import app.gov.uidai.face.sdk.UidaiFaceAuthSdk
import app.gov.uidai.face.usecase.DeviceSetupUseCase
import app.gov.uidai.face.usecase.FaceAuthUseCase
import app.gov.uidai.face.usecase.impl.DeviceSetupUseCaseImpl
import app.gov.uidai.face.usecase.impl.FaceAuthUseCaseImpl
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class FaceBindingModule {

    @Binds
    @Singleton
    abstract fun bindFaceAuthSdk(impl: UidaiFaceAuthSdk): FaceAuthSdk

    // TEMPORARY: signs on the phone with the AUA key. Before release, bind the UIDAI service's
    // approval API here instead (NotConfiguredAuaApprovalRepository is its placeholder).
    @Binds
    @Singleton
    abstract fun bindAuaApprovalRepository(impl: LocalAuaApprovalRepository): AuaApprovalRepository

    @Binds
    @Singleton
    abstract fun bindPidAuthRepository(impl: NotConfiguredPidAuthRepository): PidAuthRepository

    @Binds
    @Singleton
    abstract fun bindFaceAuthLog(impl: LogcatFaceAuthLog): FaceAuthLog

    // Singleton: its mutex serialises device registration.
    @Binds
    @Singleton
    abstract fun bindDeviceSetupUseCase(impl: DeviceSetupUseCaseImpl): DeviceSetupUseCase

    @Binds
    @Singleton
    abstract fun bindFaceAuthUseCase(impl: FaceAuthUseCaseImpl): FaceAuthUseCase

    companion object {
        @Provides
        @Singleton
        fun provideFaceAuthEnvironmentConfig(): FaceAuthEnvironmentConfig = FaceAuthEnvironmentConfig.fromBuildConfig()
    }
}
