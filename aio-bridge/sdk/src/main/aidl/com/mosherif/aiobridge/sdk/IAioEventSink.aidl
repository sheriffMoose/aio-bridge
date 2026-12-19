package com.mosherif.aiobridge.sdk;

/** The hub's side of a module's event stream: each call carries one JSON-RPC notification. */
oneway interface IAioEventSink {
    void emit(String notificationJson);
}
