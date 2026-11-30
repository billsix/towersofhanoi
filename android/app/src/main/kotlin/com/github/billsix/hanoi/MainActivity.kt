package com.github.billsix.hanoi

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.github.billsix.hanoi.databinding.ActivityMainBinding
import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.kotlin.KotlinHanoiEngine

class MainActivity : AppCompatActivity() {
    private val engine: HanoiEngine = KotlinHanoiEngine(discCount = 3)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding: ActivityMainBinding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.status.text = getString(R.string.app_name) + " " + engine.discCount
    }
}
