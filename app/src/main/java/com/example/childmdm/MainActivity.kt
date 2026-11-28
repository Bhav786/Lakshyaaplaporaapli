package com.example.childmdm

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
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

        val devicePolicyManager = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val compName = ComponentName(this, MyDeviceAdminReceiver::class.java)

        val btnEnable = findViewById<Button>(R.id.btnEnableAdmin)
        btnEnable.text = "१. Admin व सर्व परवानग्या सुरू करा"

        btnEnable.setOnClickListener {
            // १. Device Admin परवानगी
            if (!devicePolicyManager.isAdminActive(compName)) {
                val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, compName)
                intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "मुलाच्या सुरक्षिततेसाठी सक्रिय करा.")
                startActivity(intent)
            } else {
                // २. Usage Access (कोणते अ‍ॅप किती वेळ वापरले हे पाहण्यासाठी)
                Toast.makeText(this, "पुढील स्क्रीनवर Lakshya MDM ला Usage Access द्या", Toast.LENGTH_LONG).show()
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
        }

        // लोकेशन व नोटिफिकेशन परवानग्या मागणे
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), 101)

        // २४ तास चालणारी सर्व्हिस सुरू करणे
        val serviceIntent = Intent(this, MdmService::class.java)
        ContextCompat.startForegroundService(this, serviceIntent)
    }
}
