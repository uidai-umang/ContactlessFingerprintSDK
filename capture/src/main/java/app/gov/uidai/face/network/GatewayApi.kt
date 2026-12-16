package app.gov.uidai.face.network

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

interface GatewayApi {
    @POST("omg/process")
    suspend fun process(@Body body: ProcessRequest, @Tag action: GatewayAction): Response<ProcessResponse>
}