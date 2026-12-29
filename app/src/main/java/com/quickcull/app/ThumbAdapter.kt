package com.quickcull.app

import android.graphics.Color
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class ThumbAdapter(
    private val scope: CoroutineScope,
    private val onSelect: (PhotoItem) -> Unit
) : RecyclerView.Adapter<ThumbAdapter.VH>() {

    var items: List<PhotoItem> = emptyList()
    var selectedUri: Uri? = null

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val ivThumb: ImageView = view.findViewById(R.id.ivThumb)
        val vSelectedBorder: View = view.findViewById(R.id.vSelectedBorder)
        val tvIndex: TextView = view.findViewById(R.id.tvIndex)
        val tvStatusBadge: TextView = view.findViewById(R.id.tvStatusBadge)
        var loadJob: Job? = null
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_thumb, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.tvIndex.text = (position + 1).toString()
        holder.vSelectedBorder.visibility = if (item.uri == selectedUri) View.VISIBLE else View.GONE
        holder.ivThumb.alpha = if (item.deleted) 0.35f else 1.0f

        when {
            item.deleted -> {
                holder.tvStatusBadge.visibility = View.VISIBLE
                holder.tvStatusBadge.text = "✕"
                holder.tvStatusBadge.setTextColor(Color.WHITE)
                holder.tvStatusBadge.setBackgroundColor(Color.parseColor("#DC2626"))
            }
            item.kept -> {
                holder.tvStatusBadge.visibility = View.VISIBLE
                holder.tvStatusBadge.text = "★"
                holder.tvStatusBadge.setTextColor(Color.parseColor("#090A0D"))
                holder.tvStatusBadge.setBackgroundColor(Color.parseColor("#10B981"))
            }
            else -> {
                holder.tvStatusBadge.visibility = View.GONE
            }
        }

        holder.loadJob?.cancel()
        val cached = BitmapLoader.getCachedThumb(item.uri)
        if (cached != null) {
            holder.ivThumb.setImageBitmap(cached)
        } else {
            holder.ivThumb.setImageDrawable(null)
            holder.loadJob = scope.launch {
                val bmp = BitmapLoader.loadThumb(holder.itemView.context, item.uri)
                if (holder.bindingAdapterPosition == position && bmp != null) {
                    holder.ivThumb.setImageBitmap(bmp)
                }
            }
        }

        holder.itemView.setOnClickListener { onSelect(item) }
    }
}
