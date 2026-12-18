package com.gathin.tvhome;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * The launcher's link to Home Assistant: one WebSocket that receives commands ({@code glasstv_command}
 * events) and reports state ({@code glasstv_state}). Owned by {@link HomeKeyService}. Everything here runs
 * on the main thread; the socket thread's callbacks are posted over. With the link off or not set up it
 * holds no thread, no timer and no callback.
 */
final class HaLink {
    private static final String TAG = "TvHome.HaLink";
    private static final long PING_MS = 30_000L;
    private static final long STATE_MS = 60_000L;

    enum Status { NOT_CONFIGURED, CONNECTING, CONNECTED, AUTH_FAILED, NETWORK_UNREACHABLE }

    private static final HaLink INSTANCE = new HaLink();

    static HaLink get() { return INSTANCE; }

    private static volatile Status status = Status.NOT_CONFIGURED;

    static Status getStatus() { return status; }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final HaCommandRouter router = new HaCommandRouter();
    // Delays of live typing and pointer commands, logged as one line every few seconds while they are in use.
    private final LatencyStats latency = new LatencyStats();
    private long latencyQueue;
    private long lastLiveNs;
    private long pingSentNs;
    private long lastPingRttNs;

    private Context ctx;
    private boolean started;
    private String wsUrl, token, device;
    private WebSocketClient client;
    private boolean authed, authFailed, awaitingPong, warnedRefused;
    private int attempt;
    private int nextId = 1;
    private ConnectivityManager.NetworkCallback networkCallback;

    // The speaker on the home screen's Now Playing card (HaSpeaker): one render_template subscription, only
    // while Home is in front and the owner named a speaker.
    interface SpeakerListener {
        /** Null when nothing plays on the speaker or the link is down. */
        void onSpeaker(HaSpeaker.State state);
    }
    private SpeakerListener speakerListener;
    private HaSpeaker.State speaker;
    private boolean homeInFront;
    private int speakerSub = -1;
    private String speakerTemplate;
    // One-off list of media players for the settings screen's speaker picker.
    private int listSub = -1;
    private java.util.function.Consumer<java.util.List<HaSpeaker.Choice>> listCallback;

    private final Runnable reconnect = this::connect;
    private final Runnable pingTick = this::pingTick;
    private final Runnable stateTick = this::reportState;

    private HaLink() {}

    /** Commands are dispatched by name prefix; features register their own (later: the camera). */
    HaCommandRouter router() { return router; }

    /** The validated Home Assistant address (http/https, no path) for other features, or null. */
    String baseUrl() { return ctx == null ? null : HaAddress.toHttpBase(HaSettings.url(ctx)); }

    String token() { return ctx == null ? "" : HaSettings.token(ctx); }

    /** The home screen's Now Playing card; it gets the current state at once. Main thread only. */
    void setSpeakerListener(SpeakerListener l) {
        speakerListener = l;
        if (l != null) l.onSpeaker(speaker);
    }

    /** Home came to the front or left it: watch the speaker only while it is in front. Main thread only. */
    void setHomeInFront(boolean inFront) {
        homeInFront = inFront;
        syncSpeaker();
    }

    /** A button on the card: one of HaSpeaker's services, sent for the player that is showing. */
    void speakerCommand(String service) {
        HaSpeaker.State s = speaker;
        if (!authed || client == null || s == null) return;
        String msg = HaSpeaker.serviceCall(nextId++, service, s.entity);
        if (msg != null) client.send(msg);
    }

    /**
     * Asks Home Assistant once for every media player, for the speaker picker. The answer comes on the main
     * thread. False (and no answer) when the link is not connected.
     */
    boolean listSpeakers(java.util.function.Consumer<java.util.List<HaSpeaker.Choice>> callback) {
        if (!authed || client == null || callback == null) return false;
        if (listSub >= 0) client.send(HaMessages.unsubscribe(nextId++, listSub));
        listSub = nextId++;
        listCallback = callback;
        client.send(HaMessages.renderTemplate(listSub, HaSpeaker.listTemplate()));
        return true;
    }

    /** Subscribes or unsubscribes so that a subscription exists exactly while it is wanted. */
    private void syncSpeaker() {
        boolean want = homeInFront && authed && client != null && speakerTemplate != null;
        if (want && speakerSub < 0) {
            speakerSub = nextId++;
            client.send(HaMessages.renderTemplate(speakerSub, speakerTemplate));
        } else if (!want && speakerSub >= 0) {
            if (authed && client != null) client.send(HaMessages.unsubscribe(nextId++, speakerSub));
            speakerSub = -1;
            setSpeaker(null);
        }
    }

    private void setSpeaker(HaSpeaker.State s) {
        speaker = s;
        if (speakerListener != null) speakerListener.onSpeaker(s);
    }

    /** Called by HomeKeyService when it connects. */
    void start(Context c) {
        ctx = c.getApplicationContext();
        started = true;
        router.register("timer", new HaTimerCommands(this::reportState));
        refresh();
    }

    /** Called by HomeKeyService when it goes away. */
    void stop() {
        started = false;
        teardown();
        setStatus(Status.NOT_CONFIGURED);
    }

    /** Settings changed (enable switch, address, token or device name): reconnect with the new values. */
    void onSettingsChanged() {
        main.post(this::refresh);
    }

    private void refresh() {
        teardown();
        if (!started) { setStatus(Status.NOT_CONFIGURED); return; }
        HaSettings.importTokenFile(ctx);
        wsUrl = HaAddress.toWebSocketUrl(HaSettings.url(ctx));
        token = HaSettings.token(ctx);
        device = HaSettings.device(ctx);
        speakerTemplate = HaSpeaker.template(HaSpeaker.entities(HaSettings.speakers(ctx)));
        if (!HaSettings.enabled(ctx) || wsUrl == null || token.isEmpty()) {
            setStatus(Status.NOT_CONFIGURED);
            return;
        }
        SleepTimer.get().setStateObserver(this::reportState);
        registerNetworkCallback();
        attempt = 0;
        authFailed = false;
        warnedRefused = false;
        connect();
    }

    /** Closes everything and removes every callback; leaves the link idle. */
    private void teardown() {
        main.removeCallbacks(reconnect);
        main.removeCallbacks(pingTick);
        main.removeCallbacks(stateTick);
        SleepTimer.get().setStateObserver(null);
        unregisterNetworkCallback();
        WebSocketClient c = client;
        client = null;
        authed = false;
        speakerSub = -1;
        listSub = -1;
        listCallback = null;
        setSpeaker(null);
        awaitingPong = false;
        if (c != null) c.close();
    }

    private void connect() {
        if (!started || wsUrl == null) return;
        main.removeCallbacks(reconnect);
        setStatus(Status.CONNECTING);
        Session s = new Session();
        s.ws = new WebSocketClient(wsUrl, s);
        client = s.ws;
        s.ws.start();
    }

    /** Receives the socket thread's callbacks and hands them to the main thread; stale sessions are dropped. */
    private final class Session implements WebSocketClient.Listener {
        WebSocketClient ws;

        @Override public void onOpen() { /* wait for auth_required */ }

        @Override public void onText(String text) {
            long t0 = System.nanoTime();
            main.post(() -> {
                if (client != ws) return;
                // How long the message waited for the main thread (pointer and typing lag shows up here).
                latencyQueue = System.nanoTime() - t0;
                handle(text);
            });
        }

        @Override public void onClosed(Exception reason) {
            main.post(() -> { if (client == ws) onDisconnected(reason); });
        }
    }

    /** Records the delays of one pointer or typing command: queue wait, handling time, gap since the last one. */
    private void noteLive(long queueNs, long handleNs, long sentAtMs) {
        long now = System.nanoTime();
        latency.record("queue", queueNs);
        latency.record("handle", handleNs);
        // How old the command is when the TV has acted on it: the touchpad page stamps it with the phone's clock,
        // so this includes the phone's, Home Assistant's and Wi-Fi's share (clocks can differ by a few tens of ms).
        long age = System.currentTimeMillis() - sentAtMs;
        if (sentAtMs > 0 && age >= -1000 && age < 60_000) latency.record("age", Math.max(0, age) * 1_000_000L);
        if (lastLiveNs != 0 && now - lastLiveNs < 1_000_000_000L) latency.record("gap", now - lastLiveNs);
        lastLiveNs = now;
        if (latency.due(now / 1_000_000L, 5000)) {
            // The TV <-> Home Assistant round trip, from the last keep-alive ping, for comparison.
            if (lastPingRttNs > 0) latency.record("ha-ping", lastPingRttNs);
            Log.i("TvHome.Latency", latency.summary());
        }
    }

    private void handle(String text) {
        HaMessages.Incoming in = HaMessages.parse(text);
        switch (in.type) {
            case AUTH_REQUIRED:
                client.send(HaMessages.auth(token));
                break;
            case AUTH_OK:
                authed = true;
                attempt = 0;
                setStatus(Status.CONNECTED);
                client.send(HaMessages.subscribeEvents(nextId++, HaMessages.EVENT_COMMAND));
                reportState();
                speakerSub = -1;
                syncSpeaker();
                awaitingPong = false;
                main.removeCallbacks(pingTick);
                main.postDelayed(pingTick, PING_MS);
                break;
            case AUTH_INVALID:
                Log.w(TAG, "Home Assistant rejected the access token");
                authFailed = true;
                setStatus(Status.AUTH_FAILED);
                WebSocketClient c = client;
                client = null;
                authed = false;
                main.removeCallbacks(pingTick);
                main.removeCallbacks(stateTick);
                if (c != null) c.close();
                break;
            case COMMAND:
                long h0 = System.nanoTime();
                boolean live = in.command != null && (in.command.name.startsWith("mouse.")
                        || in.command.name.startsWith("kbd."));
                if (!router.dispatch(in.command, device)) {
                    if (!HaCommandRouter.addressedTo(in.command, device)) {
                        Log.w(TAG, "ignored " + in.command.name + ": it is for device \"" + in.command.device
                                + "\" and this TV is \"" + device + "\"");
                    } else {
                        Log.w(TAG, "ignored " + in.command.name + ": no handler for it");
                    }
                }
                if (live) noteLive(latencyQueue, System.nanoTime() - h0, in.command.data.optLong("ts", 0));
                break;
            case TEMPLATE:
                if (in.id == speakerSub) setSpeaker(HaSpeaker.State.from(in.result));
                if (in.id == listSub && listSub >= 0) {
                    // One answer is all the picker needs: stop the subscription at once.
                    client.send(HaMessages.unsubscribe(nextId++, listSub));
                    listSub = -1;
                    java.util.function.Consumer<java.util.List<HaSpeaker.Choice>> cb = listCallback;
                    listCallback = null;
                    if (cb != null) cb.accept(HaSpeaker.Choice.list(in.result));
                }
                break;
            case RESULT:
                if (!in.success && in.id >= 0 && in.id == speakerSub) {
                    Log.w(TAG, "Home Assistant refused to watch the speaker; check the entity ids in Speakers to show");
                }
                if (!in.success && !warnedRefused) {
                    warnedRefused = true;
                    Log.w(TAG, "Home Assistant refused a request; the token's user may need to be an administrator");
                }
                break;
            case PONG:
                if (awaitingPong) lastPingRttNs = System.nanoTime() - pingSentNs;
                awaitingPong = false;
                break;
            default:
                break;
        }
    }

    private void onDisconnected(Exception reason) {
        authed = false;
        client = null;
        speakerSub = -1;
        listSub = -1;
        listCallback = null;
        setSpeaker(null);
        main.removeCallbacks(pingTick);
        main.removeCallbacks(stateTick);
        if (authFailed || !started) return;
        Log.i(TAG, "disconnected" + (reason == null ? "" : ": " + reason.getClass().getSimpleName()));
        setStatus(hasNetwork() ? Status.CONNECTING : Status.NETWORK_UNREACHABLE);
        main.postDelayed(reconnect, HaBackoff.delayMs(attempt++));
    }

    private void pingTick() {
        if (!authed || client == null) return;
        if (awaitingPong) {
            Log.w(TAG, "no answer to ping; reconnecting");
            client.close();
            return;
        }
        awaitingPong = true;
        pingSentNs = System.nanoTime();
        client.send(HaMessages.ping(nextId++));
        main.postDelayed(pingTick, PING_MS);
    }

    /** Sends the timer state now, and again every minute while a timer runs. */
    private void reportState() {
        main.removeCallbacks(stateTick);
        if (!authed || client == null) return;
        SleepTimer t = SleepTimer.get();
        client.send(HaMessages.stateEvent(nextId++, device, t.isActive(), t.getActiveMinutes(),
                t.getRemainingMs() / 1000L));
        if (t.isActive()) main.postDelayed(stateTick, STATE_MS);
    }

    private boolean hasNetwork() {
        ConnectivityManager cm = ctx.getSystemService(ConnectivityManager.class);
        return cm != null && cm.getActiveNetwork() != null;
    }

    private void registerNetworkCallback() {
        ConnectivityManager cm = ctx.getSystemService(ConnectivityManager.class);
        if (cm == null) return;
        networkCallback = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network network) {
                main.post(() -> {
                    if (started && client == null && !authFailed && wsUrl != null) {
                        attempt = 0;
                        connect();
                    }
                });
            }
        };
        try {
            cm.registerDefaultNetworkCallback(networkCallback);
        } catch (RuntimeException e) {
            Log.w(TAG, "could not watch the network: " + e.getClass().getSimpleName());
            networkCallback = null;
        }
    }

    private void unregisterNetworkCallback() {
        if (networkCallback == null || ctx == null) return;
        ConnectivityManager cm = ctx.getSystemService(ConnectivityManager.class);
        try {
            if (cm != null) cm.unregisterNetworkCallback(networkCallback);
        } catch (RuntimeException ignored) { }
        networkCallback = null;
    }

    private static void setStatus(Status s) {
        status = s;
    }
}
