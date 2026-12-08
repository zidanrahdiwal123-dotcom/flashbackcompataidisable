package dev.compat.fbactorsdaot;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class FbActorsDaotCompat implements ClientModInitializer {

    public static final Logger LOG = LoggerFactory.getLogger("fbactors-daot-compat");

    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(OdmPlayback::clientTick);
        LOG.info("Flashback Actors x Danny's AOT compat loaded (heartbeat = {} ticks).",
                OdmPlayback.HEARTBEAT_TICKS);
    }

    /** Logs a warning with stack trace only the first time a given key is seen. */
    static void warnOnce(String key, String message, Throwable t) {
        if (WARNED.add(key)) {
            LOG.warn(message, t);
        }
    }
}
