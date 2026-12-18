package app.gov.uidai.face.di

import app.gov.uidai.face.repository.FaceAuthRepository
import app.gov.uidai.face.repository.impl.FaceAuthRepositoryImpl
import app.gov.uidai.face.usecase.FaceAuthUseCase
import app.gov.uidai.face.usecase.FaceRegistrationUseCase
import app.gov.uidai.face.usecase.impl.FaceAuthUseCaseImpl
import app.gov.uidai.face.usecase.impl.FaceRegistrationUseCaseImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class FaceBindingModule {

    // Singleton: holds the per-journey integrity token.
    @Binds
    @Singleton
    abstract fun bindFaceAuthRepository(
        impl: FaceAuthRepositoryImpl
    ): FaceAuthRepository

    @Binds
    @Singleton
    abstract fun bindFaceRegistrationUseCase(
        impl: FaceRegistrationUseCaseImpl
    ): FaceRegistrationUseCase

    @Binds
    @Singleton
    abstract fun bindFaceAuthUseCase(
        impl: FaceAuthUseCaseImpl
    ): FaceAuthUseCase
}
