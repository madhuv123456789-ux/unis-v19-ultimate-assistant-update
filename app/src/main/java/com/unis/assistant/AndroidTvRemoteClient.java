package com.unis.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Log;

import com.unis.assistant.tv.remote.Configuration;
import com.unis.assistant.tv.remote.Options;
import com.unis.assistant.tv.remote.OuterMessage;
import com.unis.assistant.tv.remote.RemoteAppLinkLaunchRequest;
import com.unis.assistant.tv.remote.RemoteConfigure;
import com.unis.assistant.tv.remote.RemoteDeviceInfo;
import com.unis.assistant.tv.remote.RemoteMessage;
import com.unis.assistant.tv.remote.RemoteSetActive;
import com.unis.assistant.tv.remote.RemoteStart;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import javax.security.auth.x500.X500Principal;

final class AndroidTvRemoteClient {
    private static final String TAG = "UNIS-AndroidTvRemote";
    private static final String SERVICE_TYPE = "_androidtvremote2._tcp.";
    private static final String KEY_ALIAS = "unis_android_tv_remote_identity_v1";
    private static final String PREFS_NAME = "unis_android_tv_remote_v1";
    private static final int PAIRING_PORT = 6467;
    private static final int REMOTE_PORT = 6466;
    private static final int REQUESTED_FEATURES = 1 | 2 | 32 | 64 | 512;
    private static final int MAX_FRAME_SIZE = 1024 * 1024;

    interface EventListener {
        void onEvent(JSONObject event);
    }

    private final Context context;
    private final EventListener eventListener;
    private final NsdManager nsdManager;
    private final WifiManager.MulticastLock multicastLock;
    private final SharedPreferences preferences;
    private final ExecutorService io = Executors.newCachedThreadPool();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable discoveryTimeout = this::finishDiscoveryTimeout;
    private final Map<String, NsdServiceInfo> discoveredDevices = new ConcurrentHashMap<>();
    private final AtomicBoolean operationInProgress = new AtomicBoolean();
    private final Object outputLock = new Object();
    private final BlockingQueue<String> pairingCodeQueue = new ArrayBlockingQueue<>(1);
    private volatile NsdManager.DiscoveryListener discoveryListener;
    private volatile SSLSocket remoteSocket;
    private volatile OutputStream remoteOutput;
    private volatile boolean remoteConnected;
    private volatile boolean closed;
    private volatile int activeFeatures;

    AndroidTvRemoteClient(Context context, EventListener eventListener) {
        this.context = context.getApplicationContext();
        this.eventListener = eventListener;
        this.nsdManager = (NsdManager) context.getSystemService(Context.NSD_SERVICE);
        WifiManager wifiManager = (WifiManager) context.getApplicationContext()
                .getSystemService(Context.WIFI_SERVICE);
        this.multicastLock = wifiManager == null ? null
                : wifiManager.createMulticastLock("unis_android_tv_discovery");
        this.preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    void startDiscovery() {
        if (closed) {
            emit("error", "Android TV remote is closed.");
            return;
        }
        if (nsdManager == null) {
            emit("error", "Android TV network discovery is unavailable on this device.");
            return;
        }
        stopDiscovery();
        discoveredDevices.clear();
        emit("scanning", "Searching this Wi-Fi network for Android TV devices…");
        try {
            if (multicastLock != null && !multicastLock.isHeld()) multicastLock.acquire();
        } catch (SecurityException e) {
            emit("error", "Android TV discovery needs Wi-Fi multicast permission.");
            return;
        }
        mainHandler.removeCallbacks(discoveryTimeout);
        mainHandler.postDelayed(discoveryTimeout, 30000);
        discoveryListener = new NsdManager.DiscoveryListener() {
            @Override public void onStartDiscoveryFailed(String serviceType, int errorCode) {
                emit("error", "TV discovery could not start (error " + errorCode + ").");
                stopDiscovery();
            }

            @Override public void onStopDiscoveryFailed(String serviceType, int errorCode) {
                Log.w(TAG, "TV discovery stop failed: " + errorCode);
            }

            @Override public void onDiscoveryStarted(String serviceType) {}

            @Override public void onDiscoveryStopped(String serviceType) {}

            @Override public void onServiceFound(NsdServiceInfo serviceInfo) {
                if (serviceInfo == null || !SERVICE_TYPE.equals(serviceInfo.getServiceType())) return;
                nsdManager.resolveService(serviceInfo, new NsdManager.ResolveListener() {
                    @Override public void onResolveFailed(NsdServiceInfo info, int errorCode) {
                        Log.w(TAG, "Could not resolve TV service " + info.getServiceName()
                                + ": " + errorCode);
                    }

                    @Override public void onServiceResolved(NsdServiceInfo info) {
                        InetAddress host = info.getHost();
                        if (host == null || info.getPort() <= 0) return;
                        String address = host.getHostAddress();
                        discoveredDevices.put(address, info);
                        emitDevices();
                    }
                });
            }

            @Override public void onServiceLost(NsdServiceInfo serviceInfo) {
                if (serviceInfo != null && serviceInfo.getHost() != null) {
                    discoveredDevices.remove(serviceInfo.getHost().getHostAddress());
                    emitDevices();
                }
            }
        };
        try {
            nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener);
        } catch (RuntimeException e) {
            stopDiscovery();
            emit("error", "TV discovery failed: " + safeMessage(e));
        }
    }

    void stopDiscovery() {
        mainHandler.removeCallbacks(discoveryTimeout);
        NsdManager.DiscoveryListener listener = discoveryListener;
        discoveryListener = null;
        if (listener != null && nsdManager != null) {
            try {
                nsdManager.stopServiceDiscovery(listener);
            } catch (IllegalArgumentException e) {
                Log.d(TAG, "TV discovery was already stopped.", e);
            }
        }
        releaseMulticastLock();
    }

    private void finishDiscoveryTimeout() {
        if (discoveryListener == null) return;
        stopDiscovery();
        emit("scanStopped", "TV scan finished. Select a discovered TV or scan again.");
    }

    void pairWithTv(String address, String name) {
        if (address == null || address.trim().isEmpty()) {
            emit("error", "Choose a discovered Android TV first.");
            return;
        }
        if (!operationInProgress.compareAndSet(false, true)) {
            emit("error", "A TV pairing or connection attempt is already running.");
            return;
        }
        stopDiscovery();
        io.execute(() -> {
            try {
                performPairing(address.trim(), name == null ? "Android TV" : name.trim());
            } catch (Exception e) {
                Log.w(TAG, "Android TV pairing failed.", e);
                emit("pairingFailed", safeMessage(e));
            } finally {
                pairingCodeQueue.clear();
                operationInProgress.set(false);
            }
        });
    }

    void submitPairingCode(String code) {
        String normalized = code == null ? "" : code.trim().replaceAll("\\s+", "");
        if (!normalized.matches("(?i)[0-9a-f]{6}")) {
            emit("pairingCodeInvalid", "Enter the six-character hexadecimal code shown on the TV.");
            return;
        }
        if (!pairingCodeQueue.offer(normalized.toUpperCase(Locale.ROOT))) {
            emit("error", "There is no TV pairing-code request waiting.");
        }
    }

    void reconnectSavedTv() {
        String address = preferences.getString("tv_address", "");
        String fingerprint = preferences.getString("tv_fingerprint", "");
        if (address.isEmpty() || fingerprint.isEmpty()) {
            emit("error", "No Android TV is paired yet. Scan for TVs and pair one first.");
            return;
        }
        if (!operationInProgress.compareAndSet(false, true)) {
            emit("error", "A TV pairing or connection attempt is already running.");
            return;
        }
        io.execute(() -> {
            try {
                connectRemote(address, fingerprint);
            } catch (Exception e) {
                Log.w(TAG, "Could not reconnect to the paired Android TV.", e);
                emit("error", "Could not reconnect to the paired Android TV: " + safeMessage(e));
            } finally {
                operationInProgress.set(false);
            }
        });
    }

    boolean isConnected() {
        return remoteConnected && remoteSocket != null && !remoteSocket.isClosed();
    }

    boolean launchAppLink(String appLink) {
        if (!isConnected()) return false;
        if (appLink == null || appLink.trim().isEmpty()) {
            emit("error", "That TV app does not have a supported launch link.");
            return false;
        }
        try {
            sendRemote(RemoteMessage.newBuilder()
                    .setRemoteAppLinkLaunchRequest(RemoteAppLinkLaunchRequest.newBuilder()
                            .setAppLink(appLink.trim()))
                    .build());
            emit("status", "App launch request sent to the Android TV.");
            return true;
        } catch (IOException e) {
            emit("error", "Could not send the TV app launch request: " + safeMessage(e));
            return false;
        }
    }

    void close() {
        closed = true;
        stopDiscovery();
        closeRemoteSocket();
        io.shutdownNow();
    }

    private void performPairing(String address, String name) throws Exception {
        emit("pairing", "Connecting securely to " + name + " for Android TV pairing…");
        Identity identity = loadOrCreateIdentity();
        CapturingTrustManager pairingTrust = new CapturingTrustManager(null);
        SSLContext pairingContext = createSslContext(identity.keyStore, pairingTrust);
        String fingerprint;
        try (SSLSocket socket = openTlsSocket(pairingContext, address, PAIRING_PORT)) {
            OutputStream output = socket.getOutputStream();
            InputStream input = socket.getInputStream();
            OuterMessage request = OuterMessage.newBuilder()
                    .setProtocolVersion(2)
                    .setStatus(OuterMessage.Status.STATUS_OK)
                    .setPairingRequest(com.unis.assistant.tv.remote.PairingRequest.newBuilder()
                            .setServiceName("atvremote")
                            .setClientName("UNIS Assistant"))
                    .build();
            writeFrame(output, request.toByteArray());

            boolean configured = false;
            while (!configured) {
                OuterMessage response = OuterMessage.parseFrom(readFrame(input));
                requirePairingStatusOk(response);
                if (response.hasPairingRequestAck()) {
                    Options.Encoding encoding = Options.Encoding.newBuilder()
                            .setType(Options.Encoding.EncodingType.ENCODING_TYPE_HEXADECIMAL)
                            .setSymbolLength(6)
                            .build();
                    OuterMessage options = OuterMessage.newBuilder()
                            .setProtocolVersion(2)
                            .setStatus(OuterMessage.Status.STATUS_OK)
                            .setOptions(Options.newBuilder()
                                    .setPreferredRole(Options.RoleType.ROLE_TYPE_INPUT)
                                    .addInputEncodings(encoding))
                            .build();
                    writeFrame(output, options.toByteArray());
                } else if (response.hasOptions()) {
                    Configuration configuration = Configuration.newBuilder()
                            .setClientRole(Options.RoleType.ROLE_TYPE_INPUT)
                            .setEncoding(Options.Encoding.newBuilder()
                                    .setType(Options.Encoding.EncodingType.ENCODING_TYPE_HEXADECIMAL)
                                    .setSymbolLength(6))
                            .build();
                    OuterMessage configMessage = OuterMessage.newBuilder()
                            .setProtocolVersion(2)
                            .setStatus(OuterMessage.Status.STATUS_OK)
                            .setConfiguration(configuration)
                            .build();
                    writeFrame(output, configMessage.toByteArray());
                } else if (response.hasConfigurationAck()) {
                    configured = true;
                } else {
                    throw new IOException("The TV sent an unexpected pairing message.");
                }
            }

            X509Certificate serverCertificate = pairingTrust.getServerCertificate();
            if (serverCertificate == null) {
                throw new CertificateException("The TV did not provide a TLS certificate.");
            }
            emit("pairingCodeRequired", "Enter the pairing code displayed on " + name + ".");
            String code = pairingCodeQueue.poll(120, TimeUnit.SECONDS);
            if (code == null) throw new IOException("TV pairing timed out waiting for the code.");
            byte[] secret = calculatePairingSecret(identity.certificate, serverCertificate, code);
            OuterMessage secretMessage = OuterMessage.newBuilder()
                    .setProtocolVersion(2)
                    .setStatus(OuterMessage.Status.STATUS_OK)
                    .setSecret(com.unis.assistant.tv.remote.Secret.newBuilder()
                            .setSecret(com.google.protobuf.ByteString.copyFrom(secret)))
                    .build();
            writeFrame(output, secretMessage.toByteArray());
            OuterMessage ack = OuterMessage.parseFrom(readFrame(input));
            requirePairingStatusOk(ack);
            if (!ack.hasSecretAck()) throw new IOException("The TV did not confirm the pairing code.");
            fingerprint = certificateFingerprint(serverCertificate);
        }
        preferences.edit().putString("tv_address", address)
                .putString("tv_name", name)
                .putString("tv_fingerprint", fingerprint)
                .apply();
        emit("pairingComplete", "Paired securely with " + name + ". Connecting to the TV remote…");
        connectRemote(address, fingerprint);
    }

    private void connectRemote(String address, String fingerprint) throws Exception {
        closeRemoteSocket();
        Identity identity = loadOrCreateIdentity();
        CountDownLatch started = new CountDownLatch(1);
        CapturingTrustManager pinnedTrust = new CapturingTrustManager(fingerprint);
        SSLSocket socket = openTlsSocket(createSslContext(identity.keyStore, pinnedTrust),
                address, REMOTE_PORT);
        socket.setSoTimeout(0);
        remoteSocket = socket;
        remoteOutput = socket.getOutputStream();
        Thread reader = new Thread(() -> readRemoteMessages(socket, started),
                "unis-android-tv-remote");
        reader.setDaemon(true);
        reader.start();
        if (!started.await(20, TimeUnit.SECONDS)) {
            closeRemoteSocket();
            throw new IOException("The Android TV did not finish starting the remote connection.");
        }
        if (!remoteConnected) throw new IOException("The Android TV remote connection closed during setup.");
    }

    private void readRemoteMessages(SSLSocket socket, CountDownLatch started) {
        boolean hadConnection = remoteConnected;
        try {
            InputStream input = socket.getInputStream();
            while (!closed && !socket.isClosed()) {
                RemoteMessage incoming = RemoteMessage.parseFrom(readFrame(input));
                if (incoming.hasRemoteConfigure()) {
                    int supported = incoming.getRemoteConfigure().getCode1();
                    activeFeatures = supported & REQUESTED_FEATURES;
                    if ((activeFeatures & 512) == 0) {
                        throw new IOException("This TV does not support app-link launching.");
                    }
                    RemoteDeviceInfo info = RemoteDeviceInfo.newBuilder()
                            .setUnknown1(1)
                            .setUnknown2("1")
                            .setPackageName("atvremote")
                            .setAppVersion("1.0.0")
                            .setModel("UNIS Assistant")
                            .setVendor("UNIS")
                            .build();
                    sendRemote(RemoteMessage.newBuilder()
                            .setRemoteConfigure(RemoteConfigure.newBuilder()
                                    .setCode1(activeFeatures)
                                    .setDeviceInfo(info))
                            .build());
                } else if (incoming.hasRemoteSetActive()) {
                    sendRemote(RemoteMessage.newBuilder()
                            .setRemoteSetActive(RemoteSetActive.newBuilder()
                                    .setActive(activeFeatures))
                            .build());
                } else if (incoming.hasRemoteStart()) {
                    RemoteStart start = incoming.getRemoteStart();
                    if (start.getStarted()) {
                        remoteConnected = true;
                        started.countDown();
                        emit("connected", "Connected to " + preferences.getString("tv_name", "Android TV")
                                + ". TV app commands are ready.");
                    }
                }
            }
        } catch (Exception e) {
            if (!closed) Log.w(TAG, "Android TV remote connection ended.", e);
        } finally {
            remoteConnected = false;
            started.countDown();
            if (remoteSocket == socket) {
                remoteSocket = null;
                remoteOutput = null;
            }
            try {
                socket.close();
            } catch (IOException e) {
                Log.d(TAG, "Could not close Android TV socket cleanly.", e);
            }
            if (hadConnection || !closed) emit("disconnected", "Android TV remote disconnected.");
        }
    }

    private void sendRemote(RemoteMessage message) throws IOException {
        byte[] data = message.toByteArray();
        synchronized (outputLock) {
            OutputStream output = remoteOutput;
            if (output == null || remoteSocket == null || remoteSocket.isClosed()) {
                throw new IOException("The Android TV remote is not connected.");
            }
            writeFrame(output, data);
        }
    }

    private Identity loadOrCreateIdentity() throws GeneralSecurityException, IOException {
        try {
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);
            if (!keyStore.containsAlias(KEY_ALIAS)) {
                KeyPairGenerator generator = KeyPairGenerator.getInstance(
                        KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore");
                generator.initialize(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                        KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setKeySize(2048)
                        .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1)
                        .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                        .setCertificateSubject(new X500Principal("CN=UNIS Assistant"))
                        .setCertificateSerialNumber(BigInteger.ONE)
                        .setCertificateNotBefore(new Date(System.currentTimeMillis() - 86400000L))
                        .setCertificateNotAfter(new Date(System.currentTimeMillis()
                                + 10L * 365 * 24 * 60 * 60 * 1000))
                        .build());
                generator.generateKeyPair();
                keyStore.load(null);
            }
            Key key = keyStore.getKey(KEY_ALIAS, null);
            Certificate certificate = keyStore.getCertificate(KEY_ALIAS);
            if (!(key instanceof PrivateKey) || !(certificate instanceof X509Certificate)) {
                throw new GeneralSecurityException("The Android TV remote identity is incomplete.");
            }
            return new Identity(keyStore, (X509Certificate) certificate);
        } catch (GeneralSecurityException | IOException e) {
            throw e;
        } catch (Exception e) {
            throw new GeneralSecurityException("Could not access the secure Android TV identity.", e);
        }
    }

    private SSLContext createSslContext(KeyStore keyStore, X509TrustManager trustManager)
            throws GeneralSecurityException {
        KeyManagerFactory keyManagerFactory = KeyManagerFactory.getInstance(
                KeyManagerFactory.getDefaultAlgorithm());
        keyManagerFactory.init(keyStore, null);
        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(keyManagerFactory.getKeyManagers(),
                new TrustManager[]{trustManager}, new SecureRandom());
        return sslContext;
    }

    private SSLSocket openTlsSocket(SSLContext context, String address, int port)
            throws IOException {
        InetAddress host = InetAddress.getByName(address);
        SSLSocket socket = (SSLSocket) context.getSocketFactory().createSocket();
        socket.connect(new InetSocketAddress(host, port), 10000);
        socket.setSoTimeout(15000);
        socket.startHandshake();
        return socket;
    }

    private byte[] calculatePairingSecret(X509Certificate clientCertificate,
            X509Certificate serverCertificate, String code) throws GeneralSecurityException {
        if (!(clientCertificate.getPublicKey() instanceof RSAPublicKey)
                || !(serverCertificate.getPublicKey() instanceof RSAPublicKey)) {
            throw new GeneralSecurityException("TV pairing requires RSA certificates.");
        }
        RSAPublicKey clientKey = (RSAPublicKey) clientCertificate.getPublicKey();
        RSAPublicKey serverKey = (RSAPublicKey) serverCertificate.getPublicKey();
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(unsignedEvenBytes(clientKey.getModulus()));
        digest.update(unsignedEvenBytes(clientKey.getPublicExponent()));
        digest.update(unsignedEvenBytes(serverKey.getModulus()));
        digest.update(unsignedEvenBytes(serverKey.getPublicExponent()));
        byte[] codeBytes = new byte[2];
        codeBytes[0] = (byte) Integer.parseInt(code.substring(2, 4), 16);
        codeBytes[1] = (byte) Integer.parseInt(code.substring(4, 6), 16);
        digest.update(codeBytes);
        byte[] result = digest.digest();
        if ((result[0] & 0xff) != Integer.parseInt(code.substring(0, 2), 16)) {
            throw new GeneralSecurityException("That pairing code is incorrect. Check the TV display and try again.");
        }
        return result;
    }

    private static byte[] unsignedEvenBytes(BigInteger number) {
        String hex = number.toString(16);
        if ((hex.length() & 1) != 0) hex = "0" + hex;
        byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return bytes;
    }

    private static String certificateFingerprint(X509Certificate certificate)
            throws GeneralSecurityException, CertificateException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded());
        StringBuilder value = new StringBuilder(digest.length * 2);
        for (byte b : digest) value.append(String.format(Locale.ROOT, "%02X", b & 0xff));
        return value.toString();
    }

    private static void requirePairingStatusOk(OuterMessage message) throws IOException {
        if (message.getStatus() != OuterMessage.Status.STATUS_OK) {
            throw new IOException("The TV rejected pairing (status "
                    + message.getStatus().getNumber() + ").");
        }
    }

    static void writeFrame(OutputStream output, byte[] data) throws IOException {
        if (data.length > MAX_FRAME_SIZE) throw new IOException("TV protocol message is too large.");
        int length = data.length;
        while ((length & ~0x7f) != 0) {
            output.write((length & 0x7f) | 0x80);
            length >>>= 7;
        }
        output.write(length);
        output.write(data);
        output.flush();
    }

    static byte[] readFrame(InputStream input) throws IOException {
        int length = 0;
        int shift = 0;
        for (int i = 0; i < 5; i++) {
            int next = input.read();
            if (next < 0) throw new IOException("The TV closed the connection.");
            length |= (next & 0x7f) << shift;
            if ((next & 0x80) == 0) break;
            shift += 7;
            if (i == 4) throw new IOException("The TV sent an invalid message length.");
        }
        if (length < 0 || length > MAX_FRAME_SIZE) {
            throw new IOException("The TV sent a message outside the supported size limit.");
        }
        byte[] data = new byte[length];
        int offset = 0;
        while (offset < length) {
            int count = input.read(data, offset, length - offset);
            if (count < 0) throw new IOException("The TV closed a partial message.");
            offset += count;
        }
        return data;
    }

    private void emitDevices() {
        JSONArray devices = new JSONArray();
        for (Map.Entry<String, NsdServiceInfo> entry : discoveredDevices.entrySet()) {
            JSONObject device = new JSONObject();
            try {
                device.put("name", entry.getValue().getServiceName());
                device.put("address", entry.getKey());
                device.put("port", entry.getValue().getPort());
                devices.put(device);
            } catch (JSONException e) {
                Log.w(TAG, "Could not format a discovered Android TV.", e);
            }
        }
        JSONObject event = new JSONObject();
        try {
            event.put("type", "devices");
            event.put("devices", devices);
        } catch (JSONException e) {
            Log.e(TAG, "Could not format discovered Android TVs.", e);
        }
        eventListener.onEvent(event);
    }

    private void emit(String type, String message) {
        JSONObject event = new JSONObject();
        try {
            event.put("type", type);
            event.put("message", message);
        } catch (JSONException e) {
            Log.e(TAG, "Could not format Android TV remote event.", e);
        }
        eventListener.onEvent(event);
    }

    private void closeRemoteSocket() {
        remoteConnected = false;
        SSLSocket socket = remoteSocket;
        remoteSocket = null;
        remoteOutput = null;
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException e) {
                Log.d(TAG, "Could not close Android TV remote socket cleanly.", e);
            }
        }
    }

    private void releaseMulticastLock() {
        if (multicastLock != null && multicastLock.isHeld()) multicastLock.release();
    }

    private static String safeMessage(Exception error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? error.getClass().getSimpleName() : message;
    }

    private final class CapturingTrustManager implements X509TrustManager {
        private final String expectedFingerprint;
        private volatile X509Certificate serverCertificate;

        CapturingTrustManager(String expectedFingerprint) {
            this.expectedFingerprint = expectedFingerprint;
        }

        @Override public void checkClientTrusted(X509Certificate[] chain, String authType)
                throws CertificateException {
            throw new CertificateException("Unexpected client certificate request.");
        }

        @Override public void checkServerTrusted(X509Certificate[] chain, String authType)
                throws CertificateException {
            if (chain == null || chain.length == 0) {
                throw new CertificateException("The TV provided no certificate.");
            }
            X509Certificate certificate = chain[0];
            certificate.checkValidity();
            try {
                if (expectedFingerprint != null
                        && !expectedFingerprint.equalsIgnoreCase(certificateFingerprint(certificate))) {
                    throw new CertificateException("The TV certificate changed; pair with this TV again.");
                }
            } catch (GeneralSecurityException e) {
                throw new CertificateException("Could not verify the TV certificate.", e);
            }
            serverCertificate = certificate;
        }

        X509Certificate getServerCertificate() {
            return serverCertificate;
        }

        @Override public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }

    private static final class Identity {
        final KeyStore keyStore;
        final X509Certificate certificate;

        Identity(KeyStore keyStore, X509Certificate certificate) {
            this.keyStore = keyStore;
            this.certificate = certificate;
        }
    }
}
