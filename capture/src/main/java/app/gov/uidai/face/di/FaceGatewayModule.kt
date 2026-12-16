package app.gov.uidai.face.di

import app.gov.uidai.face.config.FaceConfig
import app.gov.uidai.face.crypto.EnvelopeCipher
import app.gov.uidai.face.crypto.GatewayKeyStore
import app.gov.uidai.face.crypto.PidCipher
import app.gov.uidai.face.network.DeviceIdProvider
import app.gov.uidai.face.network.GatewayApi
import app.gov.uidai.face.network.GatewayHeaderInterceptor
import app.gov.uidai.face.network.GatewayRequestFactory
import app.gov.uidai.face.store.FaceSecureStore
import com.google.gson.Gson
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object FaceGatewayModule {

    @Provides @Singleton
    fun faceConfig(): FaceConfig = FaceConfig(staging = true)

    @Provides @Singleton
    fun envelopeCipher(config: FaceConfig, keyStore: GatewayKeyStore): EnvelopeCipher =
        EnvelopeCipher(config) { keyStore.privateKey() }

    @Provides @Singleton
    fun pidCipher(config: FaceConfig): PidCipher = PidCipher(config)

    @Provides @Singleton
    fun requestFactory(
        deviceIdProvider: DeviceIdProvider,
        keyStore: GatewayKeyStore,
        envelope: EnvelopeCipher
    ): GatewayRequestFactory = GatewayRequestFactory(deviceIdProvider, keyStore, envelope)

    // No logging interceptor, no Chucker: bodies carry PID / tokens.
    @Provides @Singleton @Named("faceGatewayClient")
    fun client(deviceIdProvider: DeviceIdProvider, store: FaceSecureStore): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .addInterceptor(GatewayHeaderInterceptor(deviceIdProvider, store))
            .certificatePinner(
                CertificatePinner.Builder()
                    // TODO Mitra's pins:
                    // .add("pehchaanstage.uidai.gov.in", "sha256/....")
                    // .add("operatormitra.uidai.gov.in", "sha256/....")
                    .build()
            )
            .build()

    @Provides @Singleton
    fun gatewayApi(config: FaceConfig, @Named("faceGatewayClient") client: OkHttpClient): GatewayApi =
        Retrofit.Builder()
            .baseUrl(config.baseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(Gson()))
            .build()
            .create(GatewayApi::class.java)
}