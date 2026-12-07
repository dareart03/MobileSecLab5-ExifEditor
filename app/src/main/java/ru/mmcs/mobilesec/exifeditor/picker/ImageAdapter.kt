package ru.mmcs.mobilesec.exifeditor.picker

import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.mmcs.mobilesec.exifeditor.R
import ru.mmcs.mobilesec.exifeditor.util.ImageEntry
import ru.mmcs.mobilesec.exifeditor.util.MediaStoreUtils

class ImageAdapter(
    private val onImageClick: (Uri) -> Unit
) : RecyclerView.Adapter<ImageAdapter.ImageViewHolder>() {

    private val items = mutableListOf<ImageEntry>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun submitImages(images: List<ImageEntry>) {
        items.clear()
        items.addAll(images)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ImageViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_image, parent, false)
        return ImageViewHolder(view)
    }

    override fun onBindViewHolder(holder: ImageViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        scope.cancel()
        super.onDetachedFromRecyclerView(recyclerView)
    }

    inner class ImageViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val image: ImageView = view.findViewById(R.id.image)
        private val name: TextView = view.findViewById(R.id.name)

        fun bind(item: ImageEntry) {
            image.tag = item.uri
            image.setImageDrawable(null)
            name.text = item.displayName
            itemView.setOnClickListener { onImageClick(item.uri) }

            scope.launch {
                val bitmap = withContext(Dispatchers.IO) {
                    MediaStoreUtils.loadThumbnail(itemView.context.contentResolver, item.uri)
                }
                if (image.tag == item.uri) {
                    image.setImageBitmap(bitmap)
                }
            }
        }
    }
}
