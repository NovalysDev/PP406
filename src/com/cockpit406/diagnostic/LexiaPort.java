package com.cockpit406.diagnostic;

import java.io.Closeable;
import java.io.IOException;

/** Liaison LEXIA ouverte pour une session : câble USB ou passerelle Bluetooth (08/12/2026). */
public final class LexiaPort implements Closeable {
    public final LexiaChannel channel;
    /** « câble USB » ou « passerelle Bluetooth … », pour le journal. */
    public final String description;
    public final boolean bluetooth;
    private final Closeable resource;

    public LexiaPort(LexiaChannel channel, Closeable resource, String description, boolean bluetooth) {
        this.channel = channel; this.resource = resource; this.description = description; this.bluetooth = bluetooth;
    }

    @Override public void close() throws IOException { if (resource != null) resource.close(); }
}
