package ru.mmcs.mobilesec.exifeditor.editor

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.mmcs.mobilesec.exifeditor.R
import ru.mmcs.mobilesec.exifeditor.data.ExifRepository
import ru.mmcs.mobilesec.exifeditor.data.PhotoTags
import ru.mmcs.mobilesec.exifeditor.databinding.ActivityTagEditorBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TagEditorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTagEditorBinding
    private lateinit var uri: Uri

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTagEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        supportActionBar?.title = getString(R.string.edit_tags_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val uriString = intent.getStringExtra(EXTRA_URI)
        if (uriString == null) {
            finish()
            return
        }
        uri = Uri.parse(uriString)

        binding.dateInput.setText(
            intent.getStringExtra(EXTRA_DATE) ?: defaultDate()
        )
        binding.latInput.setText(intent.getStringExtra(EXTRA_LATITUDE).orEmpty())
        binding.lonInput.setText(intent.getStringExtra(EXTRA_LONGITUDE).orEmpty())
        binding.makeInput.setText(intent.getStringExtra(EXTRA_MAKE).orEmpty())
        binding.modelInput.setText(intent.getStringExtra(EXTRA_MODEL).orEmpty())

        binding.saveButton.setOnClickListener { save() }
        binding.cancelButton.setOnClickListener { finish() }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun save() {
        binding.dateLayout.error = null
        binding.latLayout.error = null
        binding.lonLayout.error = null

        val date = binding.dateInput.text?.toString()?.trim().orEmpty()
        if (!ExifRepository.isValidDate(date)) {
            binding.dateLayout.error = getString(R.string.error_date_format)
            return
        }

        val latitudeText = binding.latInput.text?.toString()?.trim().orEmpty()
        val longitudeText = binding.lonInput.text?.toString()?.trim().orEmpty()

        val latitude: Double?
        val longitude: Double?

        if (latitudeText.isEmpty() && longitudeText.isEmpty()) {
            latitude = null
            longitude = null
        } else if (latitudeText.isEmpty() || longitudeText.isEmpty()) {
            val message = getString(R.string.error_coords_pair)
            if (latitudeText.isEmpty()) {
                binding.latLayout.error = message
            } else {
                binding.lonLayout.error = message
            }
            return
        } else {
            val latitudeValue = latitudeText.toDoubleOrNull()
            val longitudeValue = longitudeText.toDoubleOrNull()
            if (latitudeValue == null || latitudeValue !in -90.0..90.0) {
                binding.latLayout.error = getString(R.string.error_latitude)
                return
            }
            if (longitudeValue == null || longitudeValue !in -180.0..180.0) {
                binding.lonLayout.error = getString(R.string.error_longitude)
                return
            }
            latitude = latitudeValue
            longitude = longitudeValue
        }

        val tags = PhotoTags(
            dateTaken = date,
            latitude = latitude,
            longitude = longitude,
            make = binding.makeInput.text?.toString()?.trim().orEmpty().ifEmpty { null },
            model = binding.modelInput.text?.toString()?.trim().orEmpty().ifEmpty { null }
        )
        persist(tags)
    }

    private fun persist(tags: PhotoTags) {
        binding.saveButton.isEnabled = false
        binding.cancelButton.isEnabled = false
        binding.progress.isVisible = true

        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ExifRepository.write(applicationContext, uri, tags)
                }
                setResult(RESULT_OK)
                finish()
            } catch (e: Exception) {
                binding.progress.isVisible = false
                binding.saveButton.isEnabled = true
                binding.cancelButton.isEnabled = true
                AlertDialog.Builder(this@TagEditorActivity)
                    .setTitle(R.string.save_failed_title)
                    .setMessage(e.message ?: getString(R.string.save_failed_message))
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            }
        }
    }

    private fun defaultDate(): String =
        SimpleDateFormat(ExifRepository.DATE_PATTERN, Locale.US).format(Date())

    companion object {
        private const val EXTRA_URI = "extra_uri"
        private const val EXTRA_DATE = "extra_date"
        private const val EXTRA_LATITUDE = "extra_latitude"
        private const val EXTRA_LONGITUDE = "extra_longitude"
        private const val EXTRA_MAKE = "extra_make"
        private const val EXTRA_MODEL = "extra_model"

        fun createIntent(context: Context, uri: Uri, tags: PhotoTags): Intent =
            Intent(context, TagEditorActivity::class.java).apply {
                putExtra(EXTRA_URI, uri.toString())
                putExtra(EXTRA_DATE, tags.dateTaken)
                putExtra(EXTRA_LATITUDE, tags.latitude?.let { String.format(Locale.US, "%.6f", it) })
                putExtra(EXTRA_LONGITUDE, tags.longitude?.let { String.format(Locale.US, "%.6f", it) })
                putExtra(EXTRA_MAKE, tags.make)
                putExtra(EXTRA_MODEL, tags.model)
            }
    }
}
