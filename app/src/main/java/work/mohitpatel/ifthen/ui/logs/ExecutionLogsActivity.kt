package work.mohitpatel.ifthen.ui.logs

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.databinding.ActivityLogsBinding
import work.mohitpatel.ifthen.ui.applyWhiteEdgeToEdgeInsets
import kotlinx.coroutines.launch

class ExecutionLogsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLogsBinding
    private lateinit var app: IfThenApp
    private lateinit var adapter: ExecutionLogAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLogsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyWhiteEdgeToEdgeInsets(binding.root)
        app = application as IfThenApp

        adapter = ExecutionLogAdapter()
        binding.logsRecyclerView.layoutManager = LinearLayoutManager(this)
        binding.logsRecyclerView.adapter = adapter

        binding.btnBack.setOnClickListener { finish() }
        binding.btnClearLogs.setOnClickListener { app.repository.clearLogs() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.repository.logs.collect { list ->
                    adapter.submitList(list)
                }
            }
        }
    }
}
