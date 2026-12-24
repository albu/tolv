package app.tolv.android

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.Log
import java.util.Collections
import java.util.UUID

class BleScaleScanner(private val context: Context) {

    companion object {
        private const val TAG = "TOLV_BLE"
        val BODY_COMPOSITION_UUID: UUID = UUID.fromString("0000181b-0000-1000-8000-00805f9b34fb")
        val WEIGHT_SCALE_UUID: UUID = UUID.fromString("0000181d-0000-1000-8000-00805f9b34fb")
        val PARCEL_181B = ParcelUuid(BODY_COMPOSITION_UUID)
        val PARCEL_181D = ParcelUuid(WEIGHT_SCALE_UUID)
    }

    interface ScaleScanListener {
        fun onScanStarted()
        fun onReadingReceived(reading: ScaleReading)
        fun onReadingLocked(reading: ScaleReading)
        fun onScanStopped(reason: String)
        fun onError(error: String)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var scanner: BluetoothLeScanner? = null
    var isScanning = false
        private set

    private var listener: ScaleScanListener? = null
    var lastLockedSignature: String? = null

    // On-demand scan timeout: 60 seconds
    private val timeoutRunnable = Runnable {
        if (isScanning) {
            stopScan("Scan timeout (60s)")
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val record = result.scanRecord ?: return

            // 1. Try service data from record
            var data = record.getServiceData(PARCEL_181B) ?: record.getServiceData(PARCEL_181D)

            // 2. Fallback to raw advertising bytes
            if (data == null) {
                val raw = record.bytes
                if (raw != null) {
                    for (i in 0 until raw.size - 14) {
                        val b0 = raw[i].toInt() and 0xFF
                        val b1 = raw[i + 1].toInt() and 0xFF
                        val b2 = raw[i + 2].toInt() and 0xFF
                        // 0x16 = Service Data AD type, followed by 0x1B 0x18 (0x181B) or 0x1D 0x18 (0x181D)
                        if (b0 == 0x16 && (b1 == 0x1B || b1 == 0x1D) && b2 == 0x18) {
                            val sub = ByteArray(raw.size - (i + 3))
                            System.arraycopy(raw, i + 3, sub, 0, sub.size)
                            data = sub
                            break
                        }
                    }
                }
            }

            if (data != null) {
                val reading = ScaleDecoder.decode(data)
                if (reading != null) {
                    val sig = "${reading.timestamp}_${(reading.weightKg * 10).toInt()}_${reading.impedanceOhm}"
                    val isAlreadyLocked = (sig == lastLockedSignature)

                    // Lock when:
                    // 1. Stabilized with complete bioimpedance, OR
                    // 2. Stabilized and weight is removed (stepped off)
                    val isReady = (reading.isStabilized && reading.hasImpedance && reading.impedanceOhm != null) ||
                                  (reading.isStabilized && reading.isWeightRemoved)

                    if (isReady) {
                        if (!isAlreadyLocked) {
                            lastLockedSignature = sig
                            Log.i(TAG, "Scale measurement locked: $sig (stab=${reading.isStabilized}, imp=${reading.impedanceOhm}, removed=${reading.isWeightRemoved})")
                            try {
                                context.getSystemService(VibratorManager::class.java)
                                    ?.defaultVibrator
                                    ?.vibrate(VibrationEffect.createOneShot(120, VibrationEffect.DEFAULT_AMPLITUDE))
                            } catch (ignored: Exception) {}
                            listener?.onReadingLocked(reading)
                        }
                    } else if (!isAlreadyLocked) {
                        Log.i(TAG, "Live scale reading: ${reading.weightKg} kg, stab=${reading.isStabilized}")
                        listener?.onReadingReceived(reading)
                    }
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            Log.e(TAG, "Scan failed with error: $errorCode")
            isScanning = false
            listener?.onError("BLE Scan failed: code $errorCode")
        }
    }

    @Synchronized
    fun startScan(scanListener: ScaleScanListener, initialLockedSignature: String? = null) {
        if (isScanning) return
        this.listener = scanListener
        if (initialLockedSignature != null) {
            lastLockedSignature = initialLockedSignature
        }

        val bm = context.getSystemService(BluetoothManager::class.java)
        if (bm == null) {
            listener?.onError("BluetoothManager not available")
            return
        }

        val adapter: BluetoothAdapter? = bm.adapter
        if (adapter == null || !adapter.isEnabled) {
            listener?.onError("Bluetooth is turned off. Please enable Bluetooth.")
            return
        }

        scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            listener?.onError("Bluetooth LE Scanner not available")
            return
        }

        try {
            val filters = listOf(
                ScanFilter.Builder().setServiceData(PARCEL_181B, null).build(),
                ScanFilter.Builder().setServiceData(PARCEL_181D, null).build(),
                ScanFilter.Builder().setServiceUuid(PARCEL_181B).build(),
                ScanFilter.Builder().setServiceUuid(PARCEL_181D).build(),
                ScanFilter.Builder().setDeviceName("MIBFS").build()
            )

            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setReportDelay(0)
                .build()

            // Pass filters to hardware offload
            scanner?.startScan(filters, settings, scanCallback)
            isScanning = true
            Log.i(TAG, "Started BLE scale scan for 0x181B / 0x181D (45s on-demand)")

            listener?.onScanStarted()
            handler.removeCallbacks(timeoutRunnable)
            handler.postDelayed(timeoutRunnable, 60000L) // 60s on-demand window

        } catch (se: SecurityException) {
            Log.e(TAG, "Bluetooth permission missing", se)
            listener?.onError("Bluetooth permission required: ${se.message}")
        } catch (e: Exception) {
            Log.e(TAG, "Error starting scan", e)
            listener?.onError("Failed to start scan: ${e.message}")
        }
    }

    @Synchronized
    fun stopScan(reason: String) {
        if (!isScanning) return
        isScanning = false
        handler.removeCallbacks(timeoutRunnable)

        try {
            scanner?.stopScan(scanCallback)
        } catch (ignored: Exception) {}

        Log.i(TAG, "Stopped BLE scale scan: $reason")
        listener?.onScanStopped(reason)
    }
}
