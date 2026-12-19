package com.mosherif.aiobridge.sdk;

import com.mosherif.aiobridge.sdk.IAioEventSink;

/** The aio/1 module contract: JSON-RPC 2.0 requests in, responses out, as UTF-8 strings of at most 512 KB. */
interface IAioModule {
    String call(String requestJson);
    void subscribe(IAioEventSink sink);
}
