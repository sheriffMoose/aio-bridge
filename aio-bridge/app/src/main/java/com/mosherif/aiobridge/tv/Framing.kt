// Ported from tronikos/androidtvremote2 (Apache-2.0), base.py ProtobufProtocol. Modified: Kotlin port.
package com.mosherif.aiobridge.tv

import com.google.protobuf.MessageLite
import com.google.protobuf.Parser
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/** Both TV ports send protobuf messages prefixed with their varint length. */
object Framing {
    fun write(out: OutputStream, msg: MessageLite) {
        msg.writeDelimitedTo(out)
        out.flush()
    }

    fun <T> read(input: InputStream, parser: Parser<T>): T =
        parser.parseDelimitedFrom(input) ?: throw EOFException("TV closed the connection")
}
