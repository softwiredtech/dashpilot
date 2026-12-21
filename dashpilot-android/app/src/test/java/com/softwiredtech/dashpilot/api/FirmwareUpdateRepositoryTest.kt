package com.softwiredtech.dashpilot.api

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class FirmwareUpdateRepositoryTest {
    @Test fun cancelStopsTheCallEvenAfterHeadersArrive() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("firmware".toResponseBody())
                .build()
        }.build()
        val call = client.newCall(Request.Builder().url("https://example.invalid/firmware").build())
        val headers = CompletableDeferred<Unit>()
        val releaseBody = CountDownLatch(1)
        val download = launch {
            call.readResponse {
                headers.complete(Unit)
                releaseBody.await(5, TimeUnit.SECONDS)
            }
        }
        try {
            withTimeout(5_000) { headers.await() }
            download.cancelAndJoin()
            assertTrue(call.isCanceled())
        } finally {
            releaseBody.countDown()
            client.dispatcher.executorService.shutdown()
        }
    }
}
