package com.nowcent.homelab.minecraftclient.performance;

import net.minecraft.client.multiplayer.resolver.AddressCheck;
import net.minecraft.client.multiplayer.resolver.ResolvedServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

// Loading the Mojang list inside ServerNameResolver.<clinit> permanently poisons
// the class if an HTTP response is truncated. Keep the original providers and
// propagate errors as connection failures. No connection skips either check.
public final class ServerChecks implements AddressCheck {
    public static final ServerChecks INSTANCE = new ServerChecks();
    private CompletableFuture<AddressCheck> pending;

    public synchronized void warmUp() {
        if (pending == null) {
            pending = CompletableFuture.supplyAsync(AddressCheck::createFromService);
        }
    }

    private AddressCheck current() {
        CompletableFuture<AddressCheck> attempt;
        synchronized (this) {
            warmUp();
            attempt = pending;
        }
        try {
            return attempt.join();
        } catch (CompletionException failure) {
            synchronized (this) {
                if (pending == attempt) pending = null;
            }
            throw new IllegalStateException("服务器地址检查失败，请稍后重试", failure.getCause());
        }
    }

    @Override public boolean isAllowed(ServerAddress address) {
        return current().isAllowed(address);
    }

    @Override public boolean isAllowed(ResolvedServerAddress address) {
        return current().isAllowed(address);
    }
}
