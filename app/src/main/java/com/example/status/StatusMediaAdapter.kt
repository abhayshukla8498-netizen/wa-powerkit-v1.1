package com.example.status

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
import com.bumptech.glide.signature.ObjectKey
import com.example.R
import com.example.databinding.ItemStatusMediaBinding

class StatusMediaAdapter(
    private val onItemClick: (StatusMediaItem) -> Unit,
    private val onDownloadClick: (StatusMediaItem) -> Unit,
    private val onShareClick: (StatusMediaItem) -> Unit,
    private val onDeleteClick: (StatusMediaItem) -> Unit
) : ListAdapter<StatusMediaItem, StatusMediaAdapter.MediaViewHolder>(DiffCallback) {

    private val savedIds = mutableSetOf<String>()

    fun syncSavedIds(ids: Set<String>) {
        if (ids.isEmpty()) return
        val newlyAdded = mutableSetOf<String>()
        ids.forEach { id ->
            if (savedIds.add(id)) newlyAdded.add(id)
        }
        if (newlyAdded.isNotEmpty()) {
            currentList.forEachIndexed { index, item ->
                if (item.documentId in newlyAdded) {
                    notifyItemChanged(index, PAYLOAD_SAVED_STATE)
                }
            }
        }
    }

    fun markSaved(documentId: String) {
        if (savedIds.add(documentId)) {
            val index = currentList.indexOfFirst { it.documentId == documentId }
            if (index >= 0) notifyItemChanged(index, PAYLOAD_SAVED_STATE)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MediaViewHolder {
        val binding = ItemStatusMediaBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return MediaViewHolder(binding)
    }

    override fun onBindViewHolder(holder: MediaViewHolder, position: Int) {
        holder.bind(getItem(position), animateSaved = false)
    }

    override fun onBindViewHolder(
        holder: MediaViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.contains(PAYLOAD_SAVED_STATE)) {
            holder.updateActionButtonState(getItem(position), animate = true)
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    inner class MediaViewHolder(
        private val binding: ItemStatusMediaBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: StatusMediaItem, animateSaved: Boolean) {
            Glide.with(binding.ivStatusThumbnail)
                .load(item.uri)
                .signature(ObjectKey("${item.documentId}_${item.lastModified}"))
                .centerCrop()
                .transition(DrawableTransitionOptions.withCrossFade(180))
                .into(binding.ivStatusThumbnail)

            val videoVisibility = if (item.isVideo) View.VISIBLE else View.GONE
            binding.ivVideoPlay.visibility = videoVisibility
            binding.tvVideoTag.visibility = videoVisibility

            updateActionButtonState(item, animate = animateSaved)

            binding.cardMediaItem.setOnClickListener { onItemClick(item) }
            binding.btnDownloadMedia.setOnClickListener {
                if (item.isSavedItem) {
                    onDeleteClick(item)
                } else if (savedIds.contains(item.documentId)) {
                    android.widget.Toast.makeText(
                        binding.root.context,
                        R.string.status_already_saved_toast,
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                } else {
                    onDownloadClick(item)
                }
            }
            binding.btnShareMedia.setOnClickListener { onShareClick(item) }
        }

        fun updateActionButtonState(item: StatusMediaItem, animate: Boolean) {
            val context = binding.root.context
            if (item.isSavedItem) {
                binding.btnDownloadMedia.setBackgroundResource(R.drawable.bg_fab_circle_red)
                binding.btnDownloadMedia.setImageResource(R.drawable.ic_delete)
                binding.btnDownloadMedia.setColorFilter(context.getColor(R.color.white))
                binding.btnDownloadMedia.contentDescription =
                    context.getString(R.string.status_delete_desc)
            } else {
                binding.btnDownloadMedia.setBackgroundResource(R.drawable.bg_fab_circle_emerald)
                val isSaved = savedIds.contains(item.documentId)
                binding.btnDownloadMedia.setImageResource(
                    if (isSaved) R.drawable.ic_check_done else R.drawable.ic_download
                )
                binding.btnDownloadMedia.contentDescription =
                    context.getString(R.string.status_download_desc)
                if (isSaved) {
                    binding.btnDownloadMedia.setColorFilter(context.getColor(R.color.white))
                } else {
                    binding.btnDownloadMedia.clearColorFilter()
                }
            }

            if (animate) {
                binding.btnDownloadMedia.scaleX = 0.72f
                binding.btnDownloadMedia.scaleY = 0.72f
                binding.btnDownloadMedia.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .setDuration(240L)
                    .setInterpolator(OvershootInterpolator(1.6f))
                    .start()
            } else {
                binding.btnDownloadMedia.scaleX = 1.0f
                binding.btnDownloadMedia.scaleY = 1.0f
            }
        }
    }

    companion object {
        private const val PAYLOAD_SAVED_STATE = "payload_saved_state"

        private val DiffCallback = object : DiffUtil.ItemCallback<StatusMediaItem>() {
            override fun areItemsTheSame(oldItem: StatusMediaItem, newItem: StatusMediaItem): Boolean {
                return oldItem.documentId == newItem.documentId
            }

            override fun areContentsTheSame(oldItem: StatusMediaItem, newItem: StatusMediaItem): Boolean {
                return oldItem == newItem
            }
        }
    }
}
