/*
 *
 *  Copyright (c) 2022 mobile.dev inc.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 *
 */

package maestro.utils

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.net.InetSocketAddress
import java.net.Proxy

class MetricsEventListener(
    private val registry: Metrics,
    private val clientName: String,
) : EventListener() {

    override fun connectFailed(
        call: Call,
        inetSocketAddress: InetSocketAddress,
        proxy: Proxy,
        protocol: Protocol?,
        ioe: IOException
    ) {
        registry.counter(
            "http.client.errors",
            mapOf(
                "client" to clientName,
                "method" to call.request().method,
                "url" to call.request().url.host,
                "exception" to ioe.javaClass.simpleName,
                "kind" to "connect"
            )
        ).increment()
    }

    override fun callFailed(call: Call, ioe: IOException) {
        registry.counter(
            "http.client.errors",
            mapOf(
                "client" to clientName,
                "method" to call.request().method,
                "url" to call.request().url.host,
                "exception" to ioe.javaClass.simpleName,
                "kind" to "call"
            )
        ).increment()
    }

    class Factory(
        private val registry: Metrics,
        private val clientName: String,
    ) : EventListener.Factory {
        override fun create(call: Call): EventListener =
            MetricsEventListener(registry, clientName)
    }
}

// utility object to build http clients with metrics
object HttpClient {
    fun build(
        name: String,
        connectTimeout: Duration = 10.seconds,
        readTimeout: Duration = 10.seconds,
        writeTimeout: Duration = 10.seconds,
        callTimeout: Duration? = null,
        interceptors: List<Interceptor> = emptyList(),
        networkInterceptors: List<Interceptor> = emptyList(),
        protocols: List<Protocol> = listOf(Protocol.HTTP_1_1),
        metrics: Metrics = MetricsProvider.getInstance()
    ): OkHttpClient {
        val effectiveCallTimeout = callTimeout ?: maxOf(60.seconds, readTimeout)
        var b = OkHttpClient.Builder()
            .eventListenerFactory(MetricsEventListener.Factory(metrics, name))
            .connectTimeout(connectTimeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            .readTimeout(readTimeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            .writeTimeout(writeTimeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            .callTimeout(effectiveCallTimeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            .addNetworkInterceptor(Interceptor { chain ->
                val start = System.currentTimeMillis()
                val response = chain.proceed(chain.request())
                val duration = System.currentTimeMillis() - start
                metrics.timer(
                    "http.client.request.duration",
                    mapOf(
                        "client" to name,
                        "method" to chain.request().method,
                        "url" to chain.request().url.host,
                        "status" to response.code.toString()
                    )
                ).record(duration, TimeUnit.MILLISECONDS)
                response
            })
            .protocols(protocols)

        b = networkInterceptors.map { b.addNetworkInterceptor(it) }.lastOrNull() ?: b
        b = interceptors.map { b.addInterceptor(it) }.lastOrNull() ?: b

        return b.build()
    }
}
