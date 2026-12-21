package app.gov.uidai.face.di

import app.gov.uidai.face.log.FaceAuthLog
import app.gov.uidai.face.log.LogcatFaceAuthLog
import app.gov.uidai.face.repository.AuaApprovalRepository
import app.gov.uidai.face.repository.PidAuthRepository
import app.gov.uidai.face.repository.impl.NotConfiguredAuaApprovalRepository
import app.gov.uidai.face.repository.impl.NotConfiguredPidAuthRepository
import app.gov.uidai.face.sdk.FaceAuthSdk
import app.gov.uidai.face.sdk.UnavailableFaceAuthSdk
import app.gov.uidai.face.usecase.DeviceSetupUseCase
import app.gov.uidai.face.usecase.FaceAuthUseCase
import app.gov.uidai.face.usecase.impl.DeviceSetupUseCaseImpl
import app.gov.uidai.face.usecase.impl.FaceAuthUseCaseImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class FaceBindingModule {

    // Swap for UidaiFaceAuthSdk once the SDK artifact is available.
    @Binds
    @Singleton
    abstract fun bindFaceAuthSdk(impl: UnavailableFaceAuthSdk): FaceAuthSdk

    @Binds
    @Singleton
    abstract fun bindAuaApprovalRepository(impl: NotConfiguredAuaApprovalRepository): AuaApprovalRepository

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
}
