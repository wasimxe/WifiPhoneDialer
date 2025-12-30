package com.wifiphonedialer.server

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.permissionx.guolindev.PermissionX
import com.wifiphonedialer.common.models.CallState
import com.wifiphonedialer.server.databinding.ActivityMainBinding
import com.wifiphonedialer.server.service.ServerService
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var serverService: ServerService? = null
    private var isBound = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as ServerService.LocalBinder
            serverService = binder.getService()
            isBound = true
            observeService()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            isBound = false
            serverService = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        requestPermissions()
        setupUI()
        bindService()
    }

    private fun requestPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.MODIFY_AUDIO_SETTINGS,
            Manifest.permission.ACCESS_NETWORK_STATE,
            Manifest.permission.ACCESS_WIFI_STATE,
            Manifest.permission.CHANGE_WIFI_STATE
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        PermissionX.init(this)
            .permissions(permissions)
            .request { allGranted, _, _ ->
                if (!allGranted) {
                    Toast.makeText(this, "All permissions are required", Toast.LENGTH_LONG).show()
                    finish()
                }
            }
    }

    private fun setupUI() {
        binding.btnStartServer.setOnClickListener {
            serverService?.startServer()
            Toast.makeText(this, "Server started", Toast.LENGTH_SHORT).show()
        }

        binding.btnStopServer.setOnClickListener {
            serverService?.stopServer()
            Toast.makeText(this, "Server stopped", Toast.LENGTH_SHORT).show()
        }

        binding.rgForwardingMode.setOnCheckedChangeListener { _, checkedId ->
            val forwardingMode = when (checkedId) {
                R.id.rbSimForward -> "SIM_FORWARD"
                R.id.rbClientForward -> "CLIENT_FORWARD"
                else -> "SIM_FORWARD"
            }
            serverService?.setForwardingMode(forwardingMode)
        }
    }

    private fun bindService() {
        val intent = Intent(this, ServerService::class.java)
        startService(intent)
        bindService(intent, connection, Context.BIND_AUTO_CREATE)
    }

    private fun observeService() {
        // Auto-start server when service is bound
        serverService?.startServer()

        serverService?.let { service ->
            lifecycleScope.launch {
                service.isServerRunning.collect { isRunning ->
                    updateServerStatus(isRunning)
                }
            }

            lifecycleScope.launch {
                service.currentCallState.collect { state ->
                    updateCallState(state)
                }
            }

            lifecycleScope.launch {
                service.connectedClients.collect { clients ->
                    if (clients.isEmpty()) {
                        binding.tvConnectedClients.text = "Connected clients: 0"
                    } else {
                        val clientInfo = clients.entries.joinToString("\n") { (id, ip) ->
                            "• $ip"
                        }
                        binding.tvConnectedClients.text = "Connected clients: ${clients.size}\n$clientInfo"
                    }
                }
            }
        }
    }

    private fun updateServerStatus(isRunning: Boolean) {
        binding.tvServerStatus.text = if (isRunning) {
            "Server Status: Running\nIP: ${serverService?.getServerInfo()}"
        } else {
            "Server Status: Stopped"
        }

        binding.btnStartServer.isEnabled = !isRunning
        binding.btnStopServer.isEnabled = isRunning
    }

    private fun updateCallState(state: CallState) {
        binding.tvCallStatus.text = "Call Status: ${state.name}"
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isBound) {
            unbindService(connection)
            isBound = false
        }
    }
}
