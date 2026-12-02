package com.pcxx.realtimesubtitle

import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.pcxx.realtimesubtitle.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var config: AppConfig

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        config = AppConfig(this)

        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        binding.editDeepseekKey.setText(config.deepseekApiKey)
        binding.switchOverlay.isChecked = config.overlayEnabled

        // 识别语言下拉（Vosk 离线模型，单语种）
        val asrLabels = AppConfig.ASR_LANG_ENTRIES.map { it.first }
        binding.spinnerAsrLang.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item, asrLabels
        )
        binding.spinnerAsrLang.setSelection(
            AppConfig.ASR_LANG_ENTRIES.indexOfFirst { it.second == config.asrLang }.coerceAtLeast(0)
        )

        // 翻译目标下拉
        val langLabels = AppConfig.LANG_ENTRIES.map { it.first }
        binding.spinnerTranslate.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item, langLabels
        )
        binding.spinnerTranslate.setSelection(
            AppConfig.LANG_ENTRIES.indexOfFirst { it.second == config.translateTo }.coerceAtLeast(0)
        )

        binding.btnSave.setOnClickListener { save() }
    }

    private fun save() {
        val asrLang = AppConfig.ASR_LANG_ENTRIES[binding.spinnerAsrLang.selectedItemPosition].second
        val lang = AppConfig.LANG_ENTRIES[binding.spinnerTranslate.selectedItemPosition].second
        if (lang.isNotBlank() && binding.editDeepseekKey.text.toString().isBlank()) {
            Toast.makeText(this, "已开启翻译，请填写 DeepSeek API Key；或选「关闭翻译」零密钥使用", Toast.LENGTH_LONG).show()
            return
        }

        config.deepseekApiKey = binding.editDeepseekKey.text.toString()
        config.asrLang = asrLang
        config.translateTo = lang
        config.overlayEnabled = binding.switchOverlay.isChecked

        Toast.makeText(this, "配置已保存", Toast.LENGTH_SHORT).show()
        finish()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
