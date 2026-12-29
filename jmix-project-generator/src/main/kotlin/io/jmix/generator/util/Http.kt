package io.jmix.generator.util

import java.io.IOException
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit.NANOSECONDS
import java.util.concurrent.TimeoutException

/** Bounded HTTP calls shared by the repositories and the CLI. */
object Http {

    @Throws(IOException::class, InterruptedException::class)
    fun sendText(client: HttpClient, request: HttpRequest): HttpResponse<String> =
        send(client, request, HttpResponse.BodyHandlers.ofString())

    @Throws(IOException::class, InterruptedException::class)
    fun sendBytes(client: HttpClient, request: HttpRequest, maxBytes: Int): HttpResponse<ByteArray> =
        send(client, request, HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofByteArray(), maxBytes.toLong()))

    /** Bounds the complete response, including a stalled body after the headers have arrived. */
    @Throws(IOException::class, InterruptedException::class)
    fun <T> send(client: HttpClient, request: HttpRequest, handler: HttpResponse.BodyHandler<T>): HttpResponse<T> {
        val timeout = request.timeout().orElseThrow()
        val response = client.sendAsync(request, handler)
        try {
            return response.get(timeout.toNanos(), NANOSECONDS)
        } catch (e: TimeoutException) {
            response.cancel(true)
            throw HttpTimeoutException("The HTTP response timed out")
        } catch (e: InterruptedException) {
            response.cancel(true)
            throw e
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }
}
