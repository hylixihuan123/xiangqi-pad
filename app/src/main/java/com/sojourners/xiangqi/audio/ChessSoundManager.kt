package com.sojourners.xiangqi.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.sojourners.xiangqi.R
import com.sojourners.xiangqi.data.settings.SettingsManager
import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.model.Piece
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** 统一管理棋步音效和语音提示。 */
@Singleton
class ChessSoundManager @Inject constructor(
    @ApplicationContext context: Context,
    private val settingsManager: SettingsManager
) {
    private val soundPool = SoundPool.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .setMaxStreams(1)
        .build()

    private val moveSoundId = soundPool.load(context, R.raw.move, 1)
    private val eatSoundId = soundPool.load(context, R.raw.eat, 1)
    private val checkSoundId = soundPool.load(context, R.raw.check, 1)
    private val mateSoundId = soundPool.load(context, R.raw.mate, 1)
    private var lastStreamId = 0

    /** 播放普通走子音，用于棋谱导航等非新增棋步操作。 */
    fun playMoveSound() {
        play(moveSoundId)
    }

    /** 按走子后的局面，按绝杀、将军、吃子、普通走子的优先级播放提示。 */
    fun playMoveResult(before: BoardState, move: Move) {
        if (!settingsManager.enableSound) return

        val after = before.makeMove(move)
        val soundId = when {
            after.isInCheck() && after.isCheckmate() -> mateSoundId
            after.isInCheck() -> checkSoundId
            move.captured != Piece.EMPTY -> eatSoundId
            else -> moveSoundId
        }
        play(soundId)
    }

    private fun play(soundId: Int) {
        if (!settingsManager.enableSound) return
        if (lastStreamId != 0) {
            soundPool.stop(lastStreamId)
        }
        lastStreamId = soundPool.play(soundId, 1f, 1f, 0, 0, 1f)
    }
}
