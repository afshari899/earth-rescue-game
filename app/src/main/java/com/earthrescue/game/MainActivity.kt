package com.earthrescue.game

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.WindowManager

class MainActivity : Activity() {
    private var gameView: EarthRescueView? = null
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        )
        gameView = EarthRescueView(this)
        setContentView(gameView)
    }

    override fun onResume() {
        super.onResume()
        gameView?.onHostResume()
    }

    override fun onPause() {
        gameView?.onHostPause()
        super.onPause()
    }

    override fun onDestroy() {
        gameView?.onHostPause()
        gameView = null
        super.onDestroy()
    }
}
