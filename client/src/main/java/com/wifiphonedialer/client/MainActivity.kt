package com.wifiphonedialer.client

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.permissionx.guolindev.PermissionX
import com.wifiphonedialer.client.call.CallController
import com.wifiphonedialer.client.contacts.ContactsProvider
import com.wifiphonedialer.client.databinding.ActivityMainBinding
import com.wifiphonedialer.client.network.IPScanner
import com.wifiphonedialer.client.network.ServerDiscovery
import com.wifiphonedialer.client.ui.ContactsAdapter
import com.wifiphonedialer.common.Constants
import com.wifiphonedialer.common.models.ServerDiscoveryInfo
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var serverDiscovery: ServerDiscovery
    private lateinit var contactsProvider: ContactsProvider
    private lateinit var contactsAdapter: ContactsAdapter
    private lateinit var callController: CallController
    private lateinit var ipScanner: IPScanner

    private var connectedServer: ServerDiscoveryInfo? = null
    private var isScanning = false
    private var hasAttemptedConnection = false

    private val sharedPrefs by lazy {
        getSharedPreferences("WifiPhoneDialer", Context.MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        serverDiscovery = ServerDiscovery(this)
        contactsProvider = ContactsProvider(this)
        ipScanner = IPScanner()

        callController = CallController(this).also {
            Companion.callController = it
        }

        setupIncomingCallHandler()
        requestPermissions()
        setupUI()
        observeServerDiscovery()
        observeConnection()
        observeServerStatus()
    }

    private fun setupIncomingCallHandler() {
        callController.onIncomingCall = { phoneNumber ->
            runOnUiThread {
                AlertDialog.Builder(this)
                    .setTitle("Incoming Call")
                    .setMessage("Call from: $phoneNumber")
                    .setPositiveButton("Answer") { _, _ ->
                        val intent = Intent(this, CallActivity::class.java).apply {
                            putExtra("PHONE_NUMBER", phoneNumber)
                            putExtra("IS_INCOMING", true)
                        }
                        startActivity(intent)
                    }
                    .setNegativeButton("Decline", null)
                    .setCancelable(false)
                    .show()
            }
        }
    }

    private fun requestPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.MODIFY_AUDIO_SETTINGS,
            Manifest.permission.ACCESS_NETWORK_STATE,
            Manifest.permission.ACCESS_WIFI_STATE,
            Manifest.permission.CHANGE_WIFI_STATE
        )

        PermissionX.init(this)
            .permissions(permissions)
            .request { allGranted, _, _ ->
                if (allGranted) {
                    loadContacts()
                    startServerDiscovery()
                } else {
                    Toast.makeText(this, "Permissions are required", Toast.LENGTH_LONG).show()
                }
            }
    }

    private fun setupUI() {
        contactsAdapter = ContactsAdapter { contact ->
            makeCall(contact.phoneNumber)
        }

        binding.rvContacts.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = contactsAdapter
        }

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                searchContacts(s.toString())
            }
        })

        binding.btnCall.setOnClickListener {
            val number = binding.etDialNumber.text.toString()
            if (number.isNotBlank()) {
                makeCall(number)
            }
        }

        binding.btnReconnect.setOnClickListener {
            reconnectToServer()
        }
    }

    private fun observeServerDiscovery() {
        lifecycleScope.launch {
            serverDiscovery.discoveredServers.collect { servers ->
                if (servers.isNotEmpty() && connectedServer == null && !hasAttemptedConnection) {
                    val server = servers.first()
                    android.util.Log.d("MainActivity", "Server found: ${server.ipAddress}")

                    // Automatically connect to the server (only once)
                    connectedServer = server
                    hasAttemptedConnection = true
                    binding.pbConnecting.visibility = View.VISIBLE
                    binding.tvServerStatus.text = "Connecting to ${server.ipAddress}..."
                    updateConnectionIndicator(ConnectionStatus.FOUND)
                    android.util.Log.d("MainActivity", "Connecting to ${server.ipAddress}:${server.port}")
                    callController.connectToServer(server)
                } else if (servers.isEmpty() && !isScanning) {
                    android.util.Log.d("MainActivity", "No server found")
                    binding.tvServerStatus.text = "No server found"
                    updateConnectionIndicator(ConnectionStatus.SEARCHING)
                }
            }
        }
    }

    private fun observeConnection() {
        lifecycleScope.launch {
            callController.isConnected.collect { connected ->
                android.util.Log.d("MainActivity", "Connection state changed: $connected")
                if (connected) {
                    connectedServer?.let { server ->
                        // Save last connected IP
                        sharedPrefs.edit().putString("last_server_ip", server.ipAddress).apply()

                        android.util.Log.d("MainActivity", "Connected to ${server.ipAddress}")
                        binding.tvServerStatus.text = "✓ Connected • ${server.ipAddress} • Ready for calls"
                        updateConnectionIndicator(ConnectionStatus.CONNECTED)
                        binding.pbConnecting.visibility = View.GONE
                        binding.btnReconnect.visibility = View.GONE
                    }
                } else {
                    // Only show disconnected if we were previously connected
                    if (connectedServer != null) {
                        android.util.Log.d("MainActivity", "Disconnected from server")
                        binding.tvServerStatus.text = "✗ Connection lost • Tap Reconnect"
                        updateConnectionIndicator(ConnectionStatus.DISCONNECTED)
                        binding.btnReconnect.visibility = View.VISIBLE
                    }
                }
            }
        }
    }

    private fun reconnectToServer() {
        connectedServer?.let { server ->
            binding.btnReconnect.visibility = View.GONE
            binding.pbConnecting.visibility = View.VISIBLE
            binding.tvServerStatus.text = "Reconnecting to ${server.ipAddress}..."
            hasAttemptedConnection = false
            callController.connectToServer(server)
        } ?: run {
            // No previous server, show manual dialog
            val lastIp = sharedPrefs.getString("last_server_ip", null)
            showManualServerDialog(null, lastIp)
        }
    }

    private fun observeServerStatus() {
        lifecycleScope.launch {
            callController.serverStatusMessage.collect { message ->
                if (message != null) {
                    binding.tvServerBusyStatus.text = message
                    binding.tvServerBusyStatus.visibility = View.VISIBLE

                    // Change background color based on busy status
                    val isBusy = callController.serverBusy.value
                    if (isBusy) {
                        binding.tvServerBusyStatus.setBackgroundColor(android.graphics.Color.parseColor("#FF5722")) // Red
                    } else {
                        binding.tvServerBusyStatus.setBackgroundColor(android.graphics.Color.parseColor("#4CAF50")) // Green
                    }
                } else {
                    binding.tvServerBusyStatus.visibility = View.GONE
                }
            }
        }
    }

    private fun startServerDiscovery() {
        updateConnectionIndicator(ConnectionStatus.SEARCHING)
        binding.tvServerStatus.text = "Searching for server..."

        // Start mDNS discovery
        serverDiscovery.startDiscovery()

        // Start IP scanning
        lifecycleScope.launch {
            isScanning = true
            binding.pbConnecting.visibility = View.VISIBLE
            binding.tvServerStatus.text = "Scanning network (0-255)..."

            val localIp = ipScanner.getLocalIpAddress()
            if (localIp != null) {
                val foundIps = ipScanner.scanLocalNetwork(localIp)
                if (foundIps.isNotEmpty()) {
                    binding.tvServerStatus.text = "Server found at ${foundIps.first()}"
                    updateConnectionIndicator(ConnectionStatus.FOUND)
                    // Add found servers
                    foundIps.forEach { ip ->
                        serverDiscovery.addManualServer(ip, Constants.DEFAULT_SIGNALING_PORT)
                    }
                } else {
                    binding.tvServerStatus.text = "No server found on network"
                    updateConnectionIndicator(ConnectionStatus.SEARCHING)
                }
            }

            binding.pbConnecting.visibility = View.GONE
            isScanning = false
        }
    }

    private fun updateConnectionIndicator(status: ConnectionStatus) {
        val drawable = binding.connectionIndicator.background as GradientDrawable
        when (status) {
            ConnectionStatus.SEARCHING -> {
                drawable.setColor(Color.parseColor("#FF9800")) // Orange
            }
            ConnectionStatus.FOUND -> {
                drawable.setColor(Color.parseColor("#FFC107")) // Amber
            }
            ConnectionStatus.CONNECTED -> {
                drawable.setColor(Color.parseColor("#4CAF50")) // Green
            }
            ConnectionStatus.DISCONNECTED -> {
                drawable.setColor(Color.parseColor("#F44336")) // Red
            }
        }
    }

    private fun loadContacts() {
        lifecycleScope.launch {
            val contacts = contactsProvider.getContacts()
            contactsAdapter.updateContacts(contacts)
        }
    }

    private fun searchContacts(query: String) {
        lifecycleScope.launch {
            val contacts = contactsProvider.searchContacts(query)
            contactsAdapter.updateContacts(contacts)
        }
    }

    private fun makeCall(phoneNumber: String) {
        // Check for RECORD_AUDIO permission before making call
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Microphone permission required for calls", Toast.LENGTH_SHORT).show()
            requestPermissions()
            return
        }

        lifecycleScope.launch {
            if (connectedServer == null) {
                val servers = serverDiscovery.discoveredServers.value
                if (servers.isEmpty()) {
                    val lastIp = sharedPrefs.getString("last_server_ip", null)
                    showManualServerDialog(phoneNumber, lastIp)
                    return@launch
                }
            }

            if (!callController.isConnected.value) {
                Toast.makeText(this@MainActivity, "Not connected to server. Please wait...", Toast.LENGTH_SHORT).show()
                return@launch
            }

            if (callController.serverBusy.value) {
                Toast.makeText(this@MainActivity, "Server is busy with another call. Please wait...", Toast.LENGTH_LONG).show()
                return@launch
            }

            val intent = Intent(this@MainActivity, CallActivity::class.java).apply {
                putExtra("PHONE_NUMBER", phoneNumber)
            }
            startActivity(intent)
        }
    }

    private fun showManualServerDialog(phoneNumber: String? = null, defaultIp: String? = null) {
        val input = android.widget.EditText(this)
        input.hint = "Server IP address (e.g., 192.168.1.100)"

        // Pre-fill with last connected IP if available
        defaultIp?.let {
            input.setText(it)
            input.setSelection(it.length) // Place cursor at end
        }

        AlertDialog.Builder(this)
            .setTitle("Enter Server IP")
            .setMessage(if (defaultIp != null) "Last connected: $defaultIp" else "No server found automatically. Please enter server IP:")
            .setView(input)
            .setPositiveButton("Connect") { _, _ ->
                val ip = input.text.toString()
                if (ip.isNotBlank()) {
                    serverDiscovery.addManualServer(ip, Constants.DEFAULT_SIGNALING_PORT)
                    phoneNumber?.let { makeCall(it) }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_add_server -> {
                val lastIp = sharedPrefs.getString("last_server_ip", null)
                showManualServerDialog(defaultIp = lastIp)
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serverDiscovery.stopDiscovery()
    }

    enum class ConnectionStatus {
        SEARCHING, FOUND, CONNECTED, DISCONNECTED
    }

    companion object {
        var callController: CallController? = null
    }
}
