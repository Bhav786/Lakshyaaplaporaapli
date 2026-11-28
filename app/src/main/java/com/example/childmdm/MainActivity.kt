package com.example.childmdm

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.database.*

class MainActivity : AppCompatActivity() {

    private lateinit var devicePolicyManager: DevicePolicyManager
    private lateinit var compName: ComponentName
    private lateinit var database: DatabaseReference

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        devicePolicyManager = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        compName = ComponentName(this, MyDeviceAdminReceiver::class.java)

        val btnEnable = findViewById<Button>(R.id.btnEnableAdmin)
        btnEnable.setOnClickListener {
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, compName)
            intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "मुलांच्या सुरक्षिततेसाठी हे सक्रिय करणे आवश्यक आहे.")
            startActivity(intent)
        }

        database = FirebaseDatabase.getInstance().getReference("child_device/lock_screen")
        database.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val shouldLock = snapshot.getValue(Boolean::class.java) ?: false
                if (shouldLock && devicePolicyManager.isAdminActive(compName)) {
                    devicePolicyManager.lockNow()
                    database.setValue(false)
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }
}
