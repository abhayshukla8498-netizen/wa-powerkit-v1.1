package com.example.tools

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.R
import com.example.databinding.ItemSplitClipBinding

class VideoClipAdapter(
    private val onPreviewClick: (SplitVideoClip) -> Unit,
    private val onSaveClick: (SplitVideoClip) -> Unit,
    private val onShareClick: (SplitVideoClip) -> Unit
) : ListAdapter<SplitVideoClip, VideoClipAdapter.ClipViewHolder>(DiffCallback) {

    private val savedParts = mutableSetOf<Int>()

    fun resetSavedState() {
        if (savedParts.isNotEmpty()) {
            savedParts.clear()
        }
    }

    fun getSavedParts(): IntArray = savedParts.toIntArray()

    fun markSavedParts(parts: IntArray) {
        parts.forEach { markSaved(it) }
    }

    fun markSaved(partNumber: Int) {
        if (savedParts.add(partNumber)) {
            val idx = currentList.indexOfFirst { it.partNumber == partNumber }
            if (idx >= 0) notifyItemChanged(idx)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ClipViewHolder {
        val binding = ItemSplitClipBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ClipViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ClipViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ClipViewHolder(
        private val binding: ItemSplitClipBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(clip: SplitVideoClip) {
            val ctx = binding.root.context
            binding.tvClipTitle.text = ctx.getString(R.string.splitter_clip_label, clip.partNumber)
            binding.tvClipDuration.text = ctx.getString(
                R.string.splitter_clip_duration_preview,
                VideoSplitterHelper.formatDuration(clip.durationMs)
            )

            Glide.with(binding.ivClipThumbnail)
                .load(clip.file)
                .centerCrop()
                .into(binding.ivClipThumbnail)

            val isSaved = savedParts.contains(clip.partNumber)
            binding.btnSaveClip.setImageResource(
                if (isSaved) R.drawable.ic_check_done else R.drawable.ic_download
            )

            binding.cardClipItem.setOnClickListener { onPreviewClick(clip) }
            binding.btnSaveClip.setOnClickListener {
                if (savedParts.contains(clip.partNumber)) {
                    android.widget.Toast.makeText(
                        ctx,
                        R.string.status_already_saved_toast,
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                } else {
                    onSaveClick(clip)
                }
            }
            binding.btnShareClip.setOnClickListener { onShareClick(clip) }
        }
    }

    companion object {
        private val DiffCallback = object : DiffUtil.ItemCallback<SplitVideoClip>() {
            override fun areItemsTheSame(oldItem: SplitVideoClip, newItem: SplitVideoClip): Boolean {
                return oldItem.partNumber == newItem.partNumber
            }

            override fun areContentsTheSame(oldItem: SplitVideoClip, newItem: SplitVideoClip): Boolean {
                return oldItem == newItem
            }
        }
    }
}
