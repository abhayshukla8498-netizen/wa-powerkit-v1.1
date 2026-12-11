package com.example.directchat

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.data.DirectChatHistoryEntry
import com.example.databinding.ItemDirectChatHistoryBinding

class DirectChatHistoryAdapter(
    private val onFillClick: (DirectChatHistoryEntry) -> Unit,
    private val onSendClick: (DirectChatHistoryEntry) -> Unit,
    private val onDeleteClick: (DirectChatHistoryEntry) -> Unit
) : ListAdapter<DirectChatHistoryEntry, DirectChatHistoryAdapter.HistoryViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HistoryViewHolder {
        val binding = ItemDirectChatHistoryBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return HistoryViewHolder(binding)
    }

    override fun onBindViewHolder(holder: HistoryViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class HistoryViewHolder(
        private val binding: ItemDirectChatHistoryBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(entry: DirectChatHistoryEntry) {
            binding.tvHistoryPhone.text = "+${entry.countryCode} ${entry.phoneNumber}"
            if (entry.messagePreview.isNotBlank()) {
                binding.tvHistoryMessage.visibility = View.VISIBLE
                binding.tvHistoryMessage.text = entry.messagePreview
            } else {
                binding.tvHistoryMessage.visibility = View.GONE
            }

            binding.cardHistoryItem.setOnClickListener { onFillClick(entry) }
            binding.btnQuickSendHistory.setOnClickListener { onSendClick(entry) }
            binding.btnDeleteHistory.setOnClickListener { onDeleteClick(entry) }
        }
    }

    companion object {
        private val DiffCallback = object : DiffUtil.ItemCallback<DirectChatHistoryEntry>() {
            override fun areItemsTheSame(
                oldItem: DirectChatHistoryEntry,
                newItem: DirectChatHistoryEntry
            ): Boolean {
                return oldItem.countryCode == newItem.countryCode &&
                    oldItem.phoneNumber == newItem.phoneNumber
            }

            override fun areContentsTheSame(
                oldItem: DirectChatHistoryEntry,
                newItem: DirectChatHistoryEntry
            ): Boolean {
                return oldItem == newItem
            }
        }
    }
}
