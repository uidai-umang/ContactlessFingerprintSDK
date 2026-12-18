package app.gov.uidai.face.di

import android.content.Context
import android.util.Log
import app.gov.uidai.capture.BuildConfig
import app.gov.uidai.face.config.FaceConfig
import app.gov.uidai.face.crypto.EnvelopeCipher
import app.gov.uidai.face.crypto.GatewayKeyStore
import app.gov.uidai.face.crypto.PidCipher
import app.gov.uidai.face.data.remote.api.FaceGatewayApi
import app.gov.uidai.face.data.remote.network.DeviceIdProvider
import app.gov.uidai.face.data.remote.network.GatewayHeaderInterceptor
import app.gov.uidai.face.data.remote.network.GatewayRequestFactory
import app.gov.uidai.face.store.FaceSecureStore
import com.chuckerteam.chucker.api.ChuckerCollector
import com.chuckerteam.chucker.api.ChuckerInterceptor
import com.google.gson.Gson
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object FaceGatewayModule {

    @Provides @Singleton
    fun provideFaceConfig(): FaceConfig = FaceConfig(staging = true)

    @Provides @Singleton
    fun provideEnvelopeCipher(config: FaceConfig, keyStore: GatewayKeyStore): EnvelopeCipher =
        EnvelopeCipher(config) { keyStore.privateKey() }

    @Provides @Singleton
    fun providePidCipher(config: FaceConfig): PidCipher = PidCipher(config)

    @Provides @Singleton
    fun provideGatewayRequestFactory(
        deviceIdProvider: DeviceIdProvider,
        keyStore: GatewayKeyStore,
        envelope: EnvelopeCipher
    ): GatewayRequestFactory = GatewayRequestFactory(deviceIdProvider, keyStore, envelope)

    // DEBUG ONLY: Chucker + body logging (they show tokens / UID; bodies are encrypted). None in release.
    @Provides @Singleton @Named("faceGatewayClient")
    fun provideFaceGatewayOkHttpClient(
        @ApplicationContext context: Context,
        deviceIdProvider: DeviceIdProvider,
        store: FaceSecureStore
    ): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .addInterceptor(GatewayHeaderInterceptor(deviceIdProvider, store))
            .apply {
                // After GatewayHeaderInterceptor so the X-* headers are visible. Authorization is
                // redacted: it carries the SUT / L0 session token (TOKENUPGRADE) in plaintext.
                if (BuildConfig.DEBUG) {
                    addInterceptor(
                        ChuckerInterceptor.Builder(context)
                            .collector(ChuckerCollector(context))
                            .redactHeaders("Authorization")
                            .build()
                    )
                    addInterceptor(
                        HttpLoggingInterceptor { Log.d("FaceGwHttp", it) }
                            .apply {
                                level = HttpLoggingInterceptor.Level.BODY
                                redactHeader("Authorization")
                            }
                    )
                }
            }
            .certificatePinner(
                CertificatePinner.Builder().apply {
                    listOf("pehchaanstage.uidai.gov.in", "operatormitra.uidai.gov.in").forEach { host ->
                        add(
                            host,
                            "sha256/KqkYYX5LYAYP7XGemqzbtPPIA8x7BS/BbOIcAXf3j2k=", // Sectigo OV R36
                            "sha256/Douxi77vs4G+Ib/BogbTFymEYq0QSFXwSgVCaZcI09Q=", // Sectigo Root R46
                            "sha256/x4QzPSC810K5/cMjb05Qm4k3Bw5zBn4lTdO/nEW/Td4="  // USERTrust RSA
                        )
                    }
                }.build()
            )
            .build()

    @Provides @Singleton
    fun provideFaceGatewayApi(config: FaceConfig, @Named("faceGatewayClient") client: OkHttpClient): FaceGatewayApi =
        Retrofit.Builder()
            .baseUrl(config.baseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(Gson()))
            .build()
            .create(FaceGatewayApi::class.java)
}