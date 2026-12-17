package app.gov.uidai.face.data.remote.api

import app.gov.uidai.face.data.remote.network.GatewayAction
import app.gov.uidai.face.data.remote.network.ProcessRequest
import app.gov.uidai.face.data.remote.network.ProcessResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

interface FaceGatewayApi {
    @POST("omg/process")
    suspend fun process(@Body body: ProcessRequest, @Tag action: GatewayAction): Response<ProcessResponse>
}
