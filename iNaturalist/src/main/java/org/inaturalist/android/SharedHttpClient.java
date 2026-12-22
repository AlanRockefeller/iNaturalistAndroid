package org.inaturalist.android;

import okhttp3.OkHttpClient;

/**
 * Each separately built OkHttpClient has its own connection pool, which keeps threads and sockets
 * alive for minutes after a request. Clients made with get().newBuilder() share this one's pool.
 */
final class SharedHttpClient {
    private static final OkHttpClient CLIENT = new OkHttpClient();

    private SharedHttpClient() { }

    static OkHttpClient get() {
        return CLIENT;
    }
}
