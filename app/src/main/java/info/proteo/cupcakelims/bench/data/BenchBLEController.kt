package info.proteo.cupcakelims.bench.data

import android.Manifest
import android.annotation.SuppressLint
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
import android.os.ParcelUuid
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class BenchBLEDiscoveredDevice(
    val address: String,
    val name: String,
    val rssi: Int,
    val serviceUUIDs: List<String>,
    val profileHint: String?
)

sealed interface BenchBLEConnectionState {
    data object Idle : BenchBLEConnectionState
    data object Scanning : BenchBLEConnectionState
    data class Connecting(val deviceName: String) : BenchBLEConnectionState
    data class Connected(val deviceName: String) : BenchBLEConnectionState
    data class Failed(val message: String) : BenchBLEConnectionState

    val isConnected: Boolean
        get() = this is Connected

    val connectedDeviceName: String?
        get() = (this as? Connected)?.deviceName
}

@Singleton
class BenchBLEController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val knownInstanceStore: KnownInstanceStore
) {
    private val _connectionState = MutableStateFlow<BenchBLEConnectionState>(BenchBLEConnectionState.Idle)
    val connectionState: StateFlow<BenchBLEConnectionState> = _connectionState.asStateFlow()

    private val _simulatedNotice = MutableStateFlow<String?>(null)
    val simulatedNotice: StateFlow<String?> = _simulatedNotice.asStateFlow()

    val isTutorialMode: Boolean
        get() = knownInstanceStore.isTutorialActive()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _showAllDevices = MutableStateFlow(false)
    val showAllDevices: StateFlow<Boolean> = _showAllDevices.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<BenchBLEDiscoveredDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<BenchBLEDiscoveredDevice>> = _discoveredDevices.asStateFlow()

    private val _latestReadings = MutableStateFlow<List<BenchBLEReading>>(emptyList())
    val latestReadings: StateFlow<List<BenchBLEReading>> = _latestReadings.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordedLog = MutableStateFlow<List<BenchBLEReading>>(emptyList())
    val recordedLog: StateFlow<List<BenchBLEReading>> = _recordedLog.asStateFlow()

    private val _supportsPollCommand = MutableStateFlow(false)
    val supportsPollCommand: StateFlow<Boolean> = _supportsPollCommand.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val devicesByAddress = mutableMapOf<String, BluetoothDevice>()
    private val discoveredByAddress = mutableMapOf<String, BenchBLEDiscoveredDevice>()
    private val lineAccumulator = BenchBLELineAccumulator()

    private var activeGatt: BluetoothGatt? = null
    private var activeDeviceName: String = "BLE Sensor"
    private var serialWriteChar: BluetoothGattCharacteristic? = null
    private var activeScanner: BluetoothLeScanner? = null

    private val descriptorWriteQueue = ArrayDeque<Pair<BluetoothGattDescriptor, ByteArray>>()
    private val readQueue = ArrayDeque<BluetoothGattCharacteristic>()
    private var isGattOpInFlight = false

    val stateSummary: String
        get() = when (val state = _connectionState.value) {
            BenchBLEConnectionState.Idle -> "Disconnected"
            BenchBLEConnectionState.Scanning -> "Scanning for BLE instruments…"
            is BenchBLEConnectionState.Connecting -> "Connecting to ${state.deviceName}…"
            is BenchBLEConnectionState.Connected -> "Connected: ${state.deviceName}"
            is BenchBLEConnectionState.Failed -> state.message
        }

    fun requiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun bluetoothAdapter(): BluetoothAdapter? {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        _lastError.value = null
        if (knownInstanceStore.isTutorialActive()) {
            _simulatedNotice.value = "Simulated in tutorial"
            TutorialNotebook.reportSimulatedAction("BLE instrument scan")
            return
        }
        _simulatedNotice.value = null
        if (!hasScanPermission()) {
            _lastError.value = "Bluetooth scan permission is required."
            return
        }
        val adapter = bluetoothAdapter()
        if (adapter == null) {
            _lastError.value = "Bluetooth Low Energy is not supported on this device."
            return
        }
        if (!adapter.isEnabled) {
            _lastError.value = "Bluetooth is turned off. Enable Bluetooth to scan for instruments."
            return
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            _lastError.value = "BLE scanner is unavailable."
            return
        }
        stopScanInternal()
        discoveredByAddress.clear()
        devicesByAddress.clear()
        _discoveredDevices.value = emptyList()

        val filters = if (_showAllDevices.value) {
            emptyList()
        } else {
            BenchBLEGATTUUIDs.knownServiceUUIDs.map { uuidStr ->
                ScanFilter.Builder()
                    .setServiceUuid(ParcelUuid(UUID.fromString(uuidStr)))
                    .build()
            }
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        activeScanner = scanner
        _isScanning.value = true
        if (!_connectionState.value.isConnected) {
            _connectionState.value = BenchBLEConnectionState.Scanning
        }
        runCatching {
            scanner.startScan(filters, settings, scanCallback)
        }.onFailure { err ->
            Log.w(TAG, "Failed to start BLE scan", err)
            _isScanning.value = false
            _connectionState.value = BenchBLEConnectionState.Failed("Scan failed: ${err.localizedMessage ?: "unknown error"}")
            _lastError.value = "Could not start BLE scan."
        }
    }

    fun stopScan() {
        stopScanInternal()
        if (_connectionState.value == BenchBLEConnectionState.Scanning) {
            _connectionState.value = BenchBLEConnectionState.Idle
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopScanInternal() {
        if (_isScanning.value && hasScanPermission()) {
            runCatching { activeScanner?.stopScan(scanCallback) }
        }
        _isScanning.value = false
    }

    fun toggleShowAllDevices(enabled: Boolean) {
        _showAllDevices.value = enabled
        if (_isScanning.value) {
            startScan()
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(address: String) {
        _lastError.value = null
        if (!hasConnectPermission()) {
            _lastError.value = "Bluetooth connect permission is required."
            return
        }
        val device = devicesByAddress[address] ?: return
        stopScanInternal()
        closeGattInternal()

        val name = discoveredByAddress[address]?.name ?: device.name?.takeIf { it.isNotBlank() } ?: "BLE Sensor"
        activeDeviceName = name
        lineAccumulator.reset()
        _latestReadings.value = emptyList()
        _supportsPollCommand.value = false
        _connectionState.value = BenchBLEConnectionState.Connecting(name)

        activeGatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } else {
            @Suppress("DEPRECATION")
            device.connectGatt(context, false, gattCallback)
        }
    }

    fun disconnect() {
        stopScanInternal()
        closeGattInternal()
        lineAccumulator.reset()
        _latestReadings.value = emptyList()
        _isRecording.value = false
        _supportsPollCommand.value = false
        _connectionState.value = BenchBLEConnectionState.Idle
    }

    @SuppressLint("MissingPermission")
    private fun closeGattInternal() {
        descriptorWriteQueue.clear()
        readQueue.clear()
        isGattOpInFlight = false
        serialWriteChar = null
        val gatt = activeGatt
        activeGatt = null
        if (gatt != null && hasConnectPermission()) {
            runCatching {
                gatt.disconnect()
                gatt.close()
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun sendPollCommand(command: String = "S\r\n") {
        if (knownInstanceStore.isTutorialActive()) {
            _simulatedNotice.value = "Simulated in tutorial"
            TutorialNotebook.reportSimulatedAction("BLE instrument command")
            return
        }
        val gatt = activeGatt ?: return
        val writeChar = serialWriteChar ?: return
        if (!hasConnectPermission()) return
        val bytes = command.toByteArray(Charsets.UTF_8)
        val writeType = if ((writeChar.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(writeChar, bytes, writeType)
            } else {
                @Suppress("DEPRECATION")
                writeChar.writeType = writeType
                @Suppress("DEPRECATION")
                writeChar.value = bytes
                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(writeChar)
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to write BLE poll command", err)
            _lastError.value = "Failed to send poll command."
        }
    }

    fun startRecording() {
        _recordedLog.value = emptyList()
        _isRecording.value = true
    }

    fun stopRecording(): List<BenchBLEReading> {
        _isRecording.value = false
        return _recordedLog.value
    }

    fun injectSimulatedPacket(characteristicUuid: String, data: ByteArray, deviceName: String) {
        activeDeviceName = deviceName
        if (!_connectionState.value.isConnected) {
            _connectionState.value = BenchBLEConnectionState.Connected(deviceName)
        }
        handleIncomingPacket(characteristicUuid, data, deviceName)
    }

    private fun handleIncomingPacket(characteristicUuid: String, data: ByteArray, deviceName: String) {
        val normalized = BenchBLEGATTUUIDs.normalizeUUID(characteristicUuid)
        val parsed = if (normalized in BenchBLEGATTUUIDs.serialNotifyCharacteristics) {
            val lines = lineAccumulator.append(data)
            lines.flatMap { BenchBLEGATTParser.parseSerialLine(it, deviceName) }
        } else {
            BenchBLEGATTParser.parseCharacteristic(normalized, data, deviceName)
        }
        if (parsed.isEmpty()) return
        _latestReadings.value = parsed
        if (_isRecording.value) {
            _recordedLog.value = _recordedLog.value + parsed
        }
    }

    @SuppressLint("MissingPermission")
    private fun drainNextGattOp(gatt: BluetoothGatt) {
        if (isGattOpInFlight || !hasConnectPermission()) return
        val nextDesc = descriptorWriteQueue.removeFirstOrNull()
        if (nextDesc != null) {
            isGattOpInFlight = true
            val (descriptor, value) = nextDesc
            val started = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(descriptor, value) == android.bluetooth.BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    descriptor.value = value
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(descriptor)
                }
            }.getOrDefault(false)
            if (!started) {
                isGattOpInFlight = false
                drainNextGattOp(gatt)
            }
            return
        }
        val nextRead = readQueue.removeFirstOrNull()
        if (nextRead != null) {
            isGattOpInFlight = true
            val started = runCatching { gatt.readCharacteristic(nextRead) }.getOrDefault(false)
            if (!started) {
                isGattOpInFlight = false
                drainNextGattOp(gatt)
            }
        }
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val address = device.address ?: return
            val serviceUUIDs = result.scanRecord?.serviceUuids?.map { it.uuid.toString() }.orEmpty()
            val recordName = result.scanRecord?.deviceName?.takeIf { it.isNotBlank() }
            val devName = if (hasConnectPermission()) device.name?.takeIf { it.isNotBlank() } else null
            val name = recordName ?: devName ?: "Unnamed BLE Device"
            val hint = BenchBLEGATTUUIDs.profileDisplayName(serviceUUIDs)

            devicesByAddress[address] = device
            discoveredByAddress[address] = BenchBLEDiscoveredDevice(
                address = address,
                name = name,
                rssi = result.rssi,
                serviceUUIDs = serviceUUIDs,
                profileHint = hint
            )
            _discoveredDevices.value = discoveredByAddress.values
                .sortedWith(compareByDescending<BenchBLEDiscoveredDevice> { it.profileHint != null }.thenByDescending { it.rssi })
        }

        override fun onScanFailed(errorCode: Int) {
            _isScanning.value = false
            _connectionState.value = BenchBLEConnectionState.Failed("BLE scan failed (code $errorCode)")
            _lastError.value = "BLE scan failed (error code $errorCode)."
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_DISCONNECTED) {
                closeGattInternal()
                _supportsPollCommand.value = false
                _connectionState.value = BenchBLEConnectionState.Failed("Disconnected (GATT status $status)")
                _lastError.value = "BLE connection lost (status $status)."
                return
            }
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    _connectionState.value = BenchBLEConnectionState.Connected(activeDeviceName)
                    if (hasConnectPermission()) {
                        gatt.discoverServices()
                    }
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    closeGattInternal()
                    _supportsPollCommand.value = false
                    _connectionState.value = BenchBLEConnectionState.Idle
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _lastError.value = "Service discovery failed (status $status)."
                return
            }
            if (!hasConnectPermission()) return
            val cccdUuid = UUID.fromString(BenchBLEGATTUUIDs.CLIENT_CHARACTERISTIC_CONFIG)
            for (service in gatt.services) {
                for (characteristic in service.characteristics) {
                    val normalized = BenchBLEGATTUUIDs.normalizeUUID(characteristic.uuid.toString())
                    val props = characteristic.properties
                    if (normalized in BenchBLEGATTUUIDs.serialWriteCharacteristics &&
                        ((props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                            (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0)
                    ) {
                        serialWriteChar = characteristic
                        _supportsPollCommand.value = true
                    }
                    val canNotify = (props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                    val canIndicate = (props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                    if (canNotify || canIndicate) {
                        gatt.setCharacteristicNotification(characteristic, true)
                        val descriptor = characteristic.getDescriptor(cccdUuid)
                        if (descriptor != null) {
                            val value = if (canIndicate && !canNotify) {
                                BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                            } else {
                                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                            }
                            descriptorWriteQueue.addLast(descriptor to value)
                        }
                    } else if ((props and BluetoothGattCharacteristic.PROPERTY_READ) != 0) {
                        readQueue.addLast(characteristic)
                    }
                }
            }
            drainNextGattOp(gatt)
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            isGattOpInFlight = false
            drainNextGattOp(gatt)
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            isGattOpInFlight = false
            if (status == BluetoothGatt.GATT_SUCCESS && value.isNotEmpty()) {
                handleIncomingPacket(characteristic.uuid.toString(), value, activeDeviceName)
            }
            drainNextGattOp(gatt)
        }

        @Deprecated("Deprecated in Android 13")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            isGattOpInFlight = false
            @Suppress("DEPRECATION")
            val value = characteristic.value
            if (status == BluetoothGatt.GATT_SUCCESS && value != null && value.isNotEmpty()) {
                handleIncomingPacket(characteristic.uuid.toString(), value, activeDeviceName)
            }
            drainNextGattOp(gatt)
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (value.isNotEmpty()) {
                handleIncomingPacket(characteristic.uuid.toString(), value, activeDeviceName)
            }
        }

        @Deprecated("Deprecated in Android 13")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            @Suppress("DEPRECATION")
            val value = characteristic.value ?: return
            if (value.isNotEmpty()) {
                handleIncomingPacket(characteristic.uuid.toString(), value, activeDeviceName)
            }
        }
    }

    companion object {
        private const val TAG = "BenchBLEController"
    }
}
