package com.example.childmdm

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val compName = ComponentName(this, MyDeviceAdminReceiver::class.java)
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager

        val btnEnable = findViewById<Button>(R.id.btnEnableAdmin)
        btnEnable.text = "सुरक्षा परवानग्या सक्रिय करा (Activate)"

        btnEnable.setOnClickListener {
            when {
                !dpm.isAdminActive(compName) -> {
                    val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, compName)
                    intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "सुरक्षिततेसाठी सक्रिय करा.")
                    startActivity(intent)
                }
                !pm.isIgnoringBatteryOptimizations(packageName) -> {
                    Toast.makeText(this, "बॅकग्राउंडमध्ये अ‍ॅप चालू राहण्यासाठी Allow दाबा", Toast.LENGTH_LONG).show()
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    intent.data = Uri.parse("package:$packageName")
                    startActivity(intent)
                }
                else -> {
                    Toast.makeText(this, "✅ सर्व सुरक्षा परवानग्या पूर्णपणे सक्रिय आहेत!", Toast.LENGTH_LONG).show()
                }
            }
        }

        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), 101)

        val serviceIntent = Intent(this, MdmService::class.java)
        ContextCompat.startForegroundService(this, serviceIntent)
    }
}
