package com.example.data

import android.net.TrafficStats
import com.example.model.TrafficSample
import com.example.model.TrafficUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class TrafficMonitorDataSource(
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(TrafficUiState())
    val state: StateFlow<TrafficUiState> = _state.asStateFlow()

    private var monitorJob: Job? = null

    fun start() {
        if (monitorJob?.isActive == true) return
        monitorJob = scope.launch(Dispatchers.IO) {
            val initialRx = TrafficStats.getTotalRxBytes()
            val initialTx = TrafficStats.getTotalTxBytes()
            val unsupported = initialRx == TrafficStats.UNSUPPORTED.toLong() ||
                initialTx == TrafficStats.UNSUPPORTED.toLong()

            if (unsupported) {
                _state.update { it.copy(isSupported = false) }
                return@launch
            }

            var prevRx = initialRx
            var prevTx = initialTx
            var prevTimeMs = System.currentTimeMillis()
            var sessionRx = 0L
            var sessionTx = 0L

            while (isActive) {
                delay(1000L)
                val nowMs = System.currentTimeMillis()
                val elapsedSec = ((nowMs - prevTimeMs).coerceAtLeast(250L)) / 1000.0
                val currentRx = TrafficStats.getTotalRxBytes()
                val currentTx = TrafficStats.getTotalTxBytes()

                val deltaRx = (currentRx - prevRx).coerceAtLeast(0L)
                val deltaTx = (currentTx - prevTx).coerceAtLeast(0L)

                prevRx = currentRx
                prevTx = currentTx
                prevTimeMs = nowMs

                sessionRx += deltaRx
                sessionTx += deltaTx

                val rxPerSec = (deltaRx / elapsedSec).toLong()
                val txPerSec = (deltaTx / elapsedSec).toLong()

                val sample = TrafficSample(
                    timestampMs = nowMs,
                    rxBytesPerSec = rxPerSec,
                    txBytesPerSec = txPerSec,
                )

                _state.update { cur ->
                    cur.copy(
                        isSupported = true,
                        currentRxBytesPerSec = rxPerSec,
                        currentTxBytesPerSec = txPerSec,
                        peakRxBytesPerSec = maxOf(cur.peakRxBytesPerSec, rxPerSec),
                        peakTxBytesPerSec = maxOf(cur.peakTxBytesPerSec, txPerSec),
                        sessionTotalRxBytes = sessionRx,
                        sessionTotalTxBytes = sessionTx,
                        samples = (cur.samples + sample).takeLast(60),
                    )
                }
            }
        }
    }

    fun resetSession() {
        _state.update {
            it.copy(
                peakRxBytesPerSec = 0L,
                peakTxBytesPerSec = 0L,
                sessionTotalRxBytes = 0L,
                sessionTotalTxBytes = 0L,
                samples = emptyList(),
            )
        }
    }

    fun stop() {
        monitorJob?.cancel()
        monitorJob = null
    }
}
