package com.screentranslate

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.screentranslate.core.SettingsStore
import com.screentranslate.databinding.ActivityMainBinding
import com.screentranslate.engine.TranslationEngine
import com.screentranslate.service.CaptureService
import com.screentranslate.service.OverlayService

/**
 * 主界面：权限引导 + 设置 + 开始/停止。
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val settings by lazy { SettingsStore.get(this) }

    private var captureAuthorized = false

    private val projectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK && result.data != null) {
                captureAuthorized = true
                startCaptureService(result.resultCode, result.data!!)
                toast("屏幕采集已授权")
                updatePermissionButtons()
            } else {
                captureAuthorized = false
                toast("未授予屏幕采集，OCR 兜底与选区翻译不可用")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupBackendSpinner()
        restoreUi()
        setupListeners()
        updatePermissionButtons()
        updateUiState()
    }

    override fun onResume() {
        super.onResume()
        updatePermissionButtons()
        updateUiState()
    }

    // ---------- UI 初始化 ----------

    private fun setupBackendSpinner() {
        val labels = listOf(
            getString(R.string.backend_baidu),
            getString(R.string.backend_mlkit),
            getString(R.string.backend_cloud),
            getString(R.string.backend_offline_dict)
        )
        binding.spinnerBackend.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
    }

    private fun restoreUi() {
        binding.groupMode.check(
            when (settings.mode) {
                SettingsStore.TranslateMode.FULL -> R.id.rb_full
                SettingsStore.TranslateMode.SELECTION -> R.id.rb_selection
                SettingsStore.TranslateMode.OVERLAY_ONLY -> R.id.rb_overlay_only
            }
        )
        binding.spinnerBackend.setSelection(
            when (settings.backend) {
                SettingsStore.Backend.BAIDU -> 0
                SettingsStore.Backend.MLKIT -> 1
                SettingsStore.Backend.GOOGLE_CLOUD -> 2
                SettingsStore.Backend.OFFLINE_DICT -> 3
            }
        )
        binding.etApiKey.setText(settings.googleApiKey)
        binding.etBaiduAppId.setText(settings.baiduAppId)
        binding.etBaiduSecret.setText(settings.baiduSecretKey)
        binding.switchShowSource.isChecked = settings.showSource
        binding.seekOpacity.progress = ((settings.bubbleOpacity - 0.5f) / 0.5f * 10).toInt()
    }

    private fun setupListeners() {
        binding.btnOverlay.setOnClickListener { openOverlaySettings() }
        binding.btnAccessibility.setOnClickListener { openAccessibilitySettings() }
        binding.btnCapture.setOnClickListener { requestMediaProjection() }
        binding.btnNotification.setOnClickListener { requestNotificationPermission() }

        binding.btnStartStop.setOnClickListener {
            if (settings.enabled) stopTranslation() else startTranslation()
        }
    }

    // ---------- 权限 ----------

    private fun hasOverlayPermission(): Boolean = Settings.canDrawOverlays(this)

    private fun isAccessibilityEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val component = ComponentName(this, com.screentranslate.accessibility.ScreenReaderAccessibilityService::class.java)
        return enabled.contains(component.flattenToString())
    }

    private fun openOverlaySettings() {
        try {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
        }
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun requestMediaProjection() {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQ_NOTIFICATION
            )
        }
    }

    private fun updatePermissionButtons() {
        setButtonGranted(binding.btnOverlay, hasOverlayPermission())
        setButtonGranted(binding.btnAccessibility, isAccessibilityEnabled())
        // 屏幕采集每次会话重新授权；授权成功后显示"已授权"
        binding.btnCapture.text = getString(if (captureAuthorized) R.string.btn_granted else R.string.btn_grant)
        binding.btnNotification.isEnabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    }

    private fun setButtonGranted(button: android.widget.Button, granted: Boolean) {
        button.text = getString(if (granted) R.string.btn_granted else R.string.btn_grant)
    }

    // ---------- 开始 / 停止 ----------

    private fun startTranslation() {
        if (!hasOverlayPermission()) {
            toast("请先开启悬浮窗权限")
            openOverlaySettings()
            return
        }

        saveSettings()
        TranslationEngine.refreshTranslator()

        settings.enabled = true
        settings.paused = false

        // 启动悬浮窗 + 编排前台服务（显示控制球）
        ContextCompat.startForegroundService(this, Intent(this, OverlayService::class.java))

        if (settings.mode == SettingsStore.TranslateMode.SELECTION) {
            // 选区翻译必须采集屏幕
            requestMediaProjection()
        } else if (!isAccessibilityEnabled()) {
            toast("无障碍服务未开启：将无法读取文本节点。若需图片/游戏/视频场景，请授权屏幕采集以使用 OCR 兜底")
            if (settings.ocrFallbackEnabled) requestMediaProjection()
        }

        updateUiState()
    }

    private fun stopTranslation() {
        settings.enabled = false
        settings.paused = false
        captureAuthorized = false
        stopService(Intent(this, OverlayService::class.java))
        stopService(Intent(this, CaptureService::class.java))
        TranslationEngine.stop()
        updateUiState()
    }

    private fun startCaptureService(resultCode: Int, data: Intent) {
        val intent = Intent(this, CaptureService::class.java).apply {
            putExtra(CaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(CaptureService.EXTRA_DATA, data)
        }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun saveSettings() {
        settings.mode = when (binding.groupMode.checkedRadioButtonId) {
            R.id.rb_selection -> SettingsStore.TranslateMode.SELECTION
            R.id.rb_overlay_only -> SettingsStore.TranslateMode.OVERLAY_ONLY
            else -> SettingsStore.TranslateMode.FULL
        }
        settings.backend = when (binding.spinnerBackend.selectedItemPosition) {
            1 -> SettingsStore.Backend.MLKIT
            2 -> SettingsStore.Backend.GOOGLE_CLOUD
            3 -> SettingsStore.Backend.OFFLINE_DICT
            else -> SettingsStore.Backend.BAIDU
        }
        settings.baiduAppId = binding.etBaiduAppId.text?.toString()?.trim() ?: ""
        settings.baiduSecretKey = binding.etBaiduSecret.text?.toString()?.trim() ?: ""
        settings.googleApiKey = binding.etApiKey.text?.toString()?.trim() ?: ""
        settings.showSource = binding.switchShowSource.isChecked
        settings.bubbleOpacity = 0.5f + binding.seekOpacity.progress / 10f * 0.5f
    }

    private fun updateUiState() {
        if (settings.enabled) {
            binding.btnStartStop.text = getString(R.string.btn_stop)
            binding.tvStatus.text = getString(R.string.status_running)
        } else {
            binding.btnStartStop.text = getString(R.string.btn_start)
            binding.tvStatus.text = getString(R.string.status_stopped)
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private companion object {
        const val REQ_NOTIFICATION = 2001
    }
}
