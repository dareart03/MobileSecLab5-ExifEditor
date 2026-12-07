package ru.mmcs.mobilesec.exifeditor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.mmcs.mobilesec.exifeditor.data.ExifRepository
import ru.mmcs.mobilesec.exifeditor.data.PhotoTags
import ru.mmcs.mobilesec.exifeditor.databinding.ActivityMainBinding
import ru.mmcs.mobilesec.exifeditor.editor.TagEditorActivity
import ru.mmcs.mobilesec.exifeditor.picker.ImagePickerActivity
import ru.mmcs.mobilesec.exifeditor.util.MediaStoreUtils
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private var currentUri: Uri? = null
    private var currentTags: PhotoTags? = null

    private val pickImageLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == RESULT_OK && data?.data != null) {
                importPhoto(data.data!!)
            }
        }

    private val editTagsLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                currentUri?.let(::loadPhoto)
            }
        }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (hasReadPermission()) {
                openPicker()
            } else {
                Toast.makeText(this, R.string.permission_denied, Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        supportActionBar?.title = getString(R.string.app_name)

        binding.pickButton.setOnClickListener { requestPicker() }
        binding.editTagsButton.setOnClickListener { openTagEditor() }

        savedInstanceState?.getString(STATE_URI)?.let { restored ->
            val uri = Uri.parse(restored)
            currentUri = uri
            loadPhoto(uri)
        }
        updateEditButton()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        currentUri?.let { outState.putString(STATE_URI, it.toString()) }
    }

    private fun requestPicker() {
        if (hasReadPermission()) {
            openPicker()
        } else {
            permissionLauncher.launch(requiredPermissions())
        }
    }

    private fun openPicker() {
        pickImageLauncher.launch(Intent(this, ImagePickerActivity::class.java))
    }

    private fun importPhoto(source: Uri) {
        setBusy(true)
        lifecycleScope.launch {
            try {
                val imported = withContext(Dispatchers.IO) {
                    MediaStoreUtils.importImage(contentResolver, source)
                }
                currentUri = imported
                loadPhoto(imported)
            } catch (e: Exception) {
                setBusy(false)
                showError(getString(R.string.import_failed, e.message ?: e.javaClass.simpleName))
            }
        }
    }

    private fun loadPhoto(uri: Uri) {
        setBusy(true)
        lifecycleScope.launch {
            try {
                val bitmap = withContext(Dispatchers.IO) {
                    MediaStoreUtils.decodeBitmap(contentResolver, uri)
                }
                val tags = withContext(Dispatchers.IO) {
                    ExifRepository.read(contentResolver, uri)
                }

                currentUri = uri
                currentTags = tags

                binding.emptyText.isVisible = false
                binding.imageView.isVisible = true
                binding.imageView.setImageBitmap(bitmap)
                binding.fileNameText.isVisible = true
                binding.fileNameText.text = MediaStoreUtils.displayName(contentResolver, uri).orEmpty()
                binding.exifHeader.isVisible = true
                renderTags(tags)
                updateEditButton()
            } catch (e: Exception) {
                currentTags = null
                updateEditButton()
                showError(getString(R.string.load_failed, e.message ?: e.javaClass.simpleName))
            } finally {
                setBusy(false)
            }
        }
    }

    private fun renderTags(tags: PhotoTags) {
        val dash = getString(R.string.no_value)
        val rows = listOf(
            getString(R.string.tag_date) to (tags.dateTaken ?: dash),
            getString(R.string.tag_latitude) to
                (tags.latitude?.let { String.format(Locale.US, "%.6f", it) } ?: dash),
            getString(R.string.tag_longitude) to
                (tags.longitude?.let { String.format(Locale.US, "%.6f", it) } ?: dash),
            getString(R.string.tag_make) to (tags.make ?: dash),
            getString(R.string.tag_model) to (tags.model ?: dash)
        )

        binding.tagsContainer.removeAllViews()
        binding.tagsContainer.isVisible = true
        rows.forEach { (label, value) ->
            val row = layoutInflater.inflate(R.layout.item_tag, binding.tagsContainer, false)
            row.findViewById<TextView>(R.id.tagLabel).text = label
            row.findViewById<TextView>(R.id.tagValue).text = value
            binding.tagsContainer.addView(row)
        }
    }

    private fun openTagEditor() {
        val uri = currentUri ?: return
        val tags = currentTags ?: return
        editTagsLauncher.launch(TagEditorActivity.createIntent(this, uri, tags))
    }

    private fun setBusy(busy: Boolean) {
        binding.progress.isVisible = busy
        binding.pickButton.isEnabled = !busy
        binding.editTagsButton.isEnabled = !busy && currentUri != null && currentTags != null
    }

    private fun updateEditButton() {
        binding.editTagsButton.isEnabled = currentUri != null && currentTags != null
    }

    private fun hasReadPermission(): Boolean {
        val mediaPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return checkSelfPermission(mediaPermission) == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun requiredPermissions(): Array<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.READ_MEDIA_IMAGES)
        } else {
            add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        // Без этого разрешения Android вырезает GPS-теги при чтении из MediaStore.
        add(Manifest.permission.ACCESS_MEDIA_LOCATION)
    }.toTypedArray()

    private fun showError(message: String) {
        AlertDialog.Builder(this)
            .setTitle(R.string.error_title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private companion object {
        const val STATE_URI = "state_uri"
    }
}
