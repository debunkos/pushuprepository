package de.pushup.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONObject
import java.util.UUID

/**
 * Native Bluetooth-LE-Brücke für Pulssensoren (Standard-Herzfrequenzprofil 0x180D).
 * Android-WebView unterstützt Web Bluetooth nicht, deshalb übernimmt diese Klasse Suche und Verbindung.
 */
@Suppress("DEPRECATION")
@SuppressLint("MissingPermission")
class BleBridge(private val act: Activity, private val web: WebView) {
    private val hrService: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
    private val hrChar: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
    private val cccd: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private val handler = Handler(Looper.getMainLooper())
    private val found = LinkedHashMap<String, BluetoothDevice>()
    private var scanner: BluetoothLeScanner? = null
    private var gatt: BluetoothGatt? = null
    private var pendingAll = false
    private var devName = "Sensor"
    private var stopRunnable: Runnable? = null

    private fun adapter(): BluetoothAdapter? =
        (act.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private fun js(code: String) {
        web.post { web.evaluateJavascript(code, null) }
    }

    private fun needed(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    private fun hasPerms(): Boolean =
        needed().all { act.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    @JavascriptInterface
    fun scan(all: Boolean) {
        act.runOnUiThread {
            pendingAll = all
            if (hasPerms()) startScan(all) else act.requestPermissions(needed(), 2)
        }
    }

    fun onPermissionResult(ok: Boolean) {
        if (ok) startScan(pendingAll) else js("window.__bleErr('Bluetooth-Berechtigung verweigert')")
    }

    private fun startScan(all: Boolean) {
        val ad = adapter()
        if (ad == null || !ad.isEnabled) {
            js("window.__bleErr('Bluetooth ist ausgeschaltet')")
            return
        }
        stopScan()
        found.clear()
        scanner = ad.bluetoothLeScanner
        val filters: List<ScanFilter> =
            if (all) emptyList() else listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(hrService)).build())
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            scanner?.startScan(filters, settings, scanCb)
        } catch (e: Exception) {
            js("window.__bleErr('Suche nicht möglich')")
            return
        }
        val r = Runnable {
            stopScan()
            js("window.__bleScanEnd()")
        }
        stopRunnable = r
        handler.postDelayed(r, 12000)
    }

    private fun stopScan() {
        stopRunnable?.let { handler.removeCallbacks(it) }
        try {
            scanner?.stopScan(scanCb)
        } catch (e: Exception) {
        }
    }

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val d = result.device
            if (found.put(d.address, d) == null) {
                val n = d.name ?: result.scanRecord?.deviceName ?: "Unbekanntes Gerät"
                val o = JSONObject().put("a", d.address).put("n", n).put("r", result.rssi)
                js("window.__bleDev($o)")
            }
        }

        override fun onScanFailed(errorCode: Int) {
            js("window.__bleErr('Suche fehlgeschlagen ($errorCode)')")
        }
    }

    @JavascriptInterface
    fun connect(addr: String) {
        act.runOnUiThread {
            stopScan()
            val ad = adapter() ?: return@runOnUiThread
            val d = found[addr] ?: ad.getRemoteDevice(addr)
            devName = d.name ?: "Sensor"
            gatt?.close()
            gatt = d.connectGatt(act, false, gattCb, BluetoothDevice.TRANSPORT_LE)
        }
    }

    @JavascriptInterface
    fun disconnect() {
        act.runOnUiThread { gatt?.disconnect() }
    }

    fun shutdown() {
        stopScan()
        try {
            gatt?.close()
        } catch (e: Exception) {
        }
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                js("window.__bleState('disconnected')")
                g.close()
                if (gatt === g) gatt = null
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val c = g.getService(hrService)?.getCharacteristic(hrChar)
            if (c == null) {
                js("window.__bleErr('Dieses Gerät sendet keinen Standard-Puls. Herzfrequenz-Übertragung am Gerät aktivieren.')")
                g.disconnect()
                return
            }
            g.setCharacteristicNotification(c, true)
            val d = c.getDescriptor(cccd)
            if (d != null) {
                d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                g.writeDescriptor(d)
            }
            js("window.__bleState('connected'," + JSONObject.quote(devName) + ")")
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) parse(c.value)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            parse(value)
        }
    }

    private fun parse(v: ByteArray?) {
        if (v == null || v.size < 2) return
        val flags = v[0].toInt()
        val bpm = if ((flags and 1) == 0) {
            v[1].toInt() and 0xFF
        } else {
            if (v.size < 3) return
            ((v[2].toInt() and 0xFF) shl 8) or (v[1].toInt() and 0xFF)
        }
        js("window.__hr($bpm)")
    }
}
