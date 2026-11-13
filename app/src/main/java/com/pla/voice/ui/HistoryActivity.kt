package com.pla.voice.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.pla.voice.PlaApplication
import com.pla.voice.R
import com.pla.voice.data.VoiceEntry
import com.pla.voice.data.VoiceRepository
import com.pla.voice.databinding.ActivityHistoryBinding
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class HistoryActivity : AppCompatActivity() {

    private lateinit var b: ActivityHistoryBinding
    private lateinit var adapter: HistoryAdapter
    private lateinit var repo: VoiceRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityHistoryBinding.inflate(layoutInflater)
        setContentView(b.root)

        val app = application as PlaApplication
        repo = VoiceRepository(app.database.voiceDao())

        adapter = HistoryAdapter { entry -> copyToClipboard(entry) }
        b.recycler.layoutManager = LinearLayoutManager(this)
        b.recycler.adapter = adapter

        lifecycleScope.launch {
            repo.observeAll().collectLatest { list ->
                adapter.submitList(list)
                b.tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    private fun copyToClipboard(entry: VoiceEntry) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("PLA Voice", entry.finalText))
        Toast.makeText(this, getString(R.string.history_copied), Toast.LENGTH_SHORT).show()
    }
}