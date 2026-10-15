package com.example.myandroidapp

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.myandroidapp.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // 移除了启动时的硬编码文本覆盖，直接使用 activity_main.xml 中定义的文本
        binding.buttonClick.setOnClickListener {
            binding.textViewTitle.text = "欢迎使用 Android 进行开发！🎉"
        }
    }
}
