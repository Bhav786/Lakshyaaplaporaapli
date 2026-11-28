package com.example.childmdm

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.database.*

class MainActivity : AppCompatActivity() {

    private lateinit var devicePolicyManager: DevicePolicyManager
    private lateinit var compName: ComponentName
    private lateinit var rootRef: DatabaseReference
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        devicePolicyManager = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        compName = ComponentName(this, MyDeviceAdminReceiver::class.java)
        rootRef = FirebaseDatabase.getInstance().getReference("child_device")

        val btnEnable = findViewById<Button>(R.id.btnEnableAdmin)
        btnEnable.setOnClickListener {
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, compName)
            intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "मुलाच्या सुरक्षिततेसाठी हे सक्रिय करणे आवश्यक आहे.")
            startActivity(intent)
        }

        // लोकेशन परवानगी मागणे
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 101)
        }

        // १. स्क्रीन लॉक कमांड ऐकणे
        rootRef.child("lock_screen").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val shouldLock = snapshot.getValue(Boolean::class.java) ?: false
                if (shouldLock && devicePolicyManager.isAdminActive(compName)) {
                    devicePolicyManager.lockNow()
                    rootRef.child("lock_screen").setValue(false)
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        // २. दर ३० सेकंदांनी बॅटरी आणि लोकेशन पाठवणे
        startTrackingLoop()
    }

    private fun startTrackingLoop() {
        val runnable = object : Runnable {
            override fun run() {
                sendBatteryAndLocation()
                handler.postDelayed(this, 30000) // 30 सेकंद
            }
        }
        handler.post(runnable)
    }

    private fun sendBatteryAndLocation() {
        // बॅटरी टक्केवारी काढणे
        val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val batteryPct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        rootRef.child("battery").setValue(batteryPct)

        // GPS लोकेशन काढणे
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            val fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
            fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener { location ->
                    if (location != null) {
                        val locMap = mapOf(
                            "lat" to location.latitude,
                            "lng" to location.longitude
                        )
                        rootRef.child("location").setValue(locMap)
                    }
                }
        }
    }
}
