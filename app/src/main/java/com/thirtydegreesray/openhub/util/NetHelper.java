package com.thirtydegreesray.openhub.util;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.thirtydegreesray.openhub.common.AppEventBus;
import com.thirtydegreesray.openhub.common.Event;

/**
 * Tracks whether the device has a usable network.
 *
 * Works with every transport (Wi-Fi, mobile, roaming, VPN, Ethernet, Bluetooth tether).
 * The old version only recognised TYPE_WIFI and TYPE_MOBILE, so with a VPN active the
 * status was never updated and the app could believe it was offline.
 *
 * TYPE_WIFI means an unmetered network and TYPE_MOBILE a metered one. Callers only use
 * this for "is it unmetered" decisions (image loading) and "is there any network".
 */
public enum NetHelper {
	INSTANCE;

	private static final String TAG = "NetHelper";

	public static final int TYPE_DISCONNECT = 0;
	/** Connected, unmetered (Wi-Fi, Ethernet, unmetered VPN). */
	public static final int TYPE_WIFI = 1;
	/** Connected, metered (mobile data, roaming, metered hotspot or VPN over mobile). */
	public static final int TYPE_MOBILE = 2;

	private volatile int mCurNetStatus = TYPE_DISCONNECT;
	private Context mContext;
	private boolean mCallbackRegistered;

	public void init(@NonNull Context context) {
		mContext = context.getApplicationContext();
		checkNet();
		registerCallback();
	}

	/** Re-reads the current network state. */
	public void checkNet() {
		setStatus(readStatus());
	}

	private int readStatus() {
		try {
			ConnectivityManager cm = connectivity();
			if (cm == null) return TYPE_DISCONNECT;
			Network network = cm.getActiveNetwork();
			return statusOf(network == null ? null : cm.getNetworkCapabilities(network));
		} catch (Exception e) {
			Log.w(TAG, "checkNet failed", e);
			// Never report "offline" because of an error, it would block requests.
			return mCurNetStatus == TYPE_DISCONNECT ? TYPE_MOBILE : mCurNetStatus;
		}
	}

	private static int statusOf(@Nullable NetworkCapabilities caps) {
		if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
			return TYPE_DISCONNECT;
		}
		return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
				? TYPE_WIFI : TYPE_MOBILE;
	}

	private void registerCallback() {
		if (mCallbackRegistered) return;
		ConnectivityManager cm = connectivity();
		if (cm == null) return;
		try {
			cm.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
				@Override
				public void onAvailable(@NonNull Network network) {
					checkNet();
				}

				@Override
				public void onCapabilitiesChanged(@NonNull Network network,
												  @NonNull NetworkCapabilities caps) {
					setStatus(statusOf(caps));
					online(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED));
				}

				@Override
				public void onLost(@NonNull Network network) {
					mTold = false;
					checkNet();
				}
			});
			mCallbackRegistered = true;
		} catch (Exception e) {
			Log.w(TAG, "registerDefaultNetworkCallback failed", e);
		}
	}

	/**
	 * Without the network callback (the system refused it) nothing reports changes:
	 * read the state again on every query and try to register once more.
	 */
	private void refreshIfNoCallback() {
		if (mCallbackRegistered || mContext == null) return;
		checkNet();
		long now = android.os.SystemClock.elapsedRealtime();
		if (now - mLastRegisterTry < 30_000L) return;
		mLastRegisterTry = now;
		registerCallback();
	}

	private volatile long mLastRegisterTry;

	private final java.util.Set<Runnable> mOnline = new java.util.concurrent.CopyOnWriteArraySet<>();

	/** The listeners know about the network of now. */
	private volatile boolean mTold = true;
	private final android.os.Handler mMain = new android.os.Handler(android.os.Looper.getMainLooper());
	/** The listeners hear of a new network every {@link #TELL_EVERY_MS}, {@link #TELL_TIMES} times. */
	private static final long TELL_EVERY_MS = 4_000L;
	private static final int TELL_TIMES = 16;
	private int mTellsLeft; // main thread
	private final Runnable mTell = new Runnable() {
		@Override
		public void run() {
			if (mCurNetStatus == TYPE_DISCONNECT) return;
			TokenRefresher.networkIsBack();
			for (Runnable listener : mOnline) listener.run();
			if (--mTellsLeft > 0) mMain.postDelayed(this, TELL_EVERY_MS);
		}
	};
	/** Android has not said that the network works: some never get that far, tried anyway. */
	private final Runnable mTellAnyway = () -> online(true);

	/**
	 * A new network works some seconds after it is there: Android checks it first (VALIDATED).
	 * Behind a VPN it can take another 15 seconds, while the first try fails. So the listeners
	 * are told again for a minute; who is loading or has loaded ignores it.
	 */
	private synchronized void online(boolean works) {
		if (!works || mTold || mCurNetStatus == TYPE_DISCONNECT) return;
		mTold = true;
		mMain.removeCallbacks(mTellAnyway);
		mMain.removeCallbacks(mTell);
		mMain.post(() -> {
			mMain.removeCallbacks(mTell);
			mTellsLeft = TELL_TIMES;
			mTell.run();
		});
	}

	/** Runs on the main thread each time the phone has a working network after it had none. */
	public void addOnline(@NonNull Runnable listener) {
		mOnline.add(listener);
	}

	public void removeOnline(@NonNull Runnable listener) {
		mOnline.remove(listener);
	}

	private void setStatus(int status) {
		int previous = mCurNetStatus;
		mCurNetStatus = status;
		if (status == TYPE_DISCONNECT) {
			mTold = false;
		} else if (previous == TYPE_DISCONNECT && !mTold) {
			mMain.removeCallbacks(mTellAnyway);
			mMain.postDelayed(mTellAnyway, 10_000L);
		}
		if (previous != status) {
			AppEventBus.INSTANCE.getEventBus().post(new Event.NetChangedEvent(previous, status));
		}
	}

	@Nullable
	private ConnectivityManager connectivity() {
		return mContext == null ? null
				: (ConnectivityManager) mContext.getSystemService(Context.CONNECTIVITY_SERVICE);
	}

	/** Any usable network. */
	@NonNull
	public Boolean getNetEnabled() {
		refreshIfNoCallback();
		return mCurNetStatus != TYPE_DISCONNECT;
	}

	public int getNetStatus() {
		refreshIfNoCallback();
		return mCurNetStatus;
	}
}
