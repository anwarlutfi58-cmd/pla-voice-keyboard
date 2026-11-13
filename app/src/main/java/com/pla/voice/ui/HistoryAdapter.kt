package com.pla.voice.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.pla.voice.R
import com.pla.voice.data.VoiceEntry
import com.pla.voice.databinding.ItemHistoryBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HistoryAdapter(
    private val onClick: (VoiceEntry) -> Unit
) : ListAdapter<VoiceEntry, HistoryAdapter.VH>(DIFF) {

    inner class VH(val b: ItemHistoryBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val e = getItem(position)
        holder.b.tvTime.text = fmt.format(Date(e.timestamp))
        holder.b.tvFinal.text = e.finalText

        if (e.rawText.isNotBlank() && e.rawText != e.finalText) {
            holder.b.tvRaw.visibility = android.view.View.VISIBLE
            holder.b.tvRaw.text = "Asli: ${e.rawText}"
        } else {
            holder.b.tvRaw.visibility = android.view.View.GONE
        }

        val badges = mutableListOf<String>()
        if (e.isQuestion) badges += holder.itemView.context.getString(R.string.history_question_badge)
        if (e.translated) badges += "${holder.itemView.context.getString(R.string.history_translated_badge)} → ${e.targetLang}"
        if (badges.isEmpty()) {
            holder.b.tvBadge.visibility = android.view.View.GONE
        } else {
            holder.b.tvBadge.visibility = android.view.View.VISIBLE
            holder.b.tvBadge.text = badges.joinToString(" • ")
        }

        holder.b.root.setOnClickListener { onClick(e) }
        holder.b.root.contentDescription = buildString {
            append(fmt.format(Date(e.timestamp))).append(". ")
            append(e.finalText)
            if (e.isQuestion) append(". Pertanyaan")
            if (e.translated) append(". Diterjemahkan ke ").append(e.targetLang)
        }
    }

    companion object {
        private val fmt = SimpleDateFormat("dd MMM yyyy • HH:mm", Locale("id", "ID"))
        private val DIFF = object : DiffUtil.ItemCallback<VoiceEntry>() {
            override fun areItemsTheSame(a: VoiceEntry, b: VoiceEntry) = a.id == b.id
            override fun areContentsTheSame(a: VoiceEntry, b: VoiceEntry) = a == b
        }
    }
}