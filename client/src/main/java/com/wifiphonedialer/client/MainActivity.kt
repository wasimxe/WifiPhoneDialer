package com.wifiphonedialer.client

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.permissionx.guolindev.PermissionX
import com.wifiphonedialer.client.call.CallController
import com.wifiphonedialer.client.contacts.ContactsProvider
import com.wifiphonedialer.client.databinding.ActivityMainBinding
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

    private var connectedServer: ServerDiscoveryInfo? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        serverDiscovery = ServerDiscovery(this)
        contactsProvider = ContactsProvider(this)
        callController = CallController(this)

        requestPermissions()
        setupUI()
        setupDialer()
        observeServerDiscovery()
        observeConnection()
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
    }

    private fun setupDialer() {
        binding.btnCall.setOnClickListener {
            val number = binding.etDialNumber.text.toString()
            if (number.isNotBlank()) {
                makeCall(number)
            }
        }

        // Dial pad buttons
        val dialButtons = mapOf(
            binding.btn0 to "0", binding.btn1 to "1", binding.btn2 to "2",
            binding.btn3 to "3", binding.btn4 to "4", binding.btn5 to "5",
            binding.btn6 to "6", binding.btn7 to "7", binding.btn8 to "8",
            binding.btn9 to "9", binding.btnStar to "*", binding.btnHash to "#"
        )

        dialButtons.forEach { (button, digit) ->
            button.setOnClickListener {
                binding.etDialNumber.append(digit)
            }
        }

        binding.btnBackspace.setOnClickListener {
            val text = binding.etDialNumber.text.toString()
            if (text.isNotEmpty()) {
                binding.etDialNumber.setText(text.dropLast(1))
                binding.etDialNumber.setSelection(binding.etDialNumber.text.length)
            }
        }
    }

    private fun observeServerDiscovery() {
        lifecycleScope.launch {
            serverDiscovery.discoveredServers.collect { servers ->
                if (servers.isNotEmpty() && connectedServer == null) {
                    binding.tvServerStatus.text = "Server found: ${servers.first().serverName}"
                } else if (servers.isEmpty()) {
                    binding.tvServerStatus.text = "No server found"
                }
            }
        }
    }

    private fun observeConnection() {
        lifecycleScope.launch {
            callController.isConnected.collect { connected ->
                binding.tvConnectionStatus.text = if (connected) {
                    "Connected to server"
                } else {
                    "Not connected"
                }
            }
        }
    }

    private fun startServerDiscovery() {
        serverDiscovery.startDiscovery()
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
        lifecycleScope.launch {
            val servers = serverDiscovery.discoveredServers.value

            if (servers.isEmpty()) {
                showManualServerDialog(phoneNumber)
                return@launch
            }

            val server = connectedServer ?: servers.first()
            connectedServer = server

            callController.connectToServer(server)

            val intent = Intent(this@MainActivity, CallActivity::class.java).apply {
                putExtra("PHONE_NUMBER", phoneNumber)
            }
            startActivity(intent)
        }
    }

    private fun showManualServerDialog(phoneNumber: String? = null) {
        val input = android.widget.EditText(this)
        input.hint = "Server IP address"

        AlertDialog.Builder(this)
            .setTitle("Enter Server IP")
            .setMessage("No server found automatically. Please enter server IP:")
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
                showManualServerDialog()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serverDiscovery.stopDiscovery()
    }

    companion object {
        var callController: CallController? = null
    }
}
