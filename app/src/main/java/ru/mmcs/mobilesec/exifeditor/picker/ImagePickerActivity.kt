package ru.mmcs.mobilesec.exifeditor.picker

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.mmcs.mobilesec.exifeditor.R
import ru.mmcs.mobilesec.exifeditor.databinding.ActivityImagePickerBinding
import ru.mmcs.mobilesec.exifeditor.util.MediaStoreUtils

class ImagePickerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityImagePickerBinding

    private val adapter = ImageAdapter { uri ->
        setResult(RESULT_OK, Intent().setData(uri))
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityImagePickerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        supportActionBar?.title = getString(R.string.pick_image_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        binding.recyclerView.layoutManager = GridLayoutManager(this, 3)
        binding.recyclerView.adapter = adapter

        loadImages()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun loadImages() {
        binding.progress.isVisible = true
        lifecycleScope.launch {
            try {
                val images = withContext(Dispatchers.IO) {
                    MediaStoreUtils.queryImages(contentResolver)
                }
                adapter.submitImages(images)
                binding.emptyText.isVisible = images.isEmpty()
            } catch (e: SecurityException) {
                Toast.makeText(
                    this@ImagePickerActivity,
                    R.string.permission_denied,
                    Toast.LENGTH_LONG
                ).show()
                binding.emptyText.isVisible = true
            } finally {
                binding.progress.isVisible = false
            }
        }
    }
}
