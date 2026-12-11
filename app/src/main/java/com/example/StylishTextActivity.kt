package com.example

import android.os.Build
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.example.databinding.ActivityStylishTextBinding
import com.example.stylish.BlankMessageFragment
import com.example.stylish.StylishFontsFragment
import com.example.stylish.TextToEmojiFragment
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.registerSlideTransitions
import com.google.android.material.tabs.TabLayoutMediator

class StylishTextActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStylishTextBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerSlideTransitions()
        binding = ActivityStylishTextBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyEdgeToEdgeInsets()
        binding.btnBack.setOnClickListener { finish() }
        setupTabsAndPager()
    }

    override fun finish() {
        super.finish()
        applyBackSlideTransitionLegacy()
    }

    private fun applyEdgeToEdgeInsets() {
        val baseHorizontal = binding.llTopContainer.paddingLeft
        val baseTop = binding.llTopContainer.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(binding.stylishRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            binding.llTopContainer.updatePadding(
                left = bars.left + baseHorizontal,
                top = bars.top + baseTop,
                right = bars.right + baseHorizontal
            )
            binding.viewPager.updatePadding(bottom = bars.bottom)
            insets
        }
    }

    private fun setupTabsAndPager() {
        binding.viewPager.offscreenPageLimit = 2
        binding.viewPager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount(): Int = 3

            override fun createFragment(position: Int): Fragment {
                return when (position) {
                    0 -> BlankMessageFragment()
                    1 -> StylishFontsFragment()
                    else -> TextToEmojiFragment()
                }
            }
        }

        TabLayoutMediator(binding.tabLayout, binding.viewPager) { tab, position ->
            tab.text = when (position) {
                0 -> getString(R.string.stylish_tab_blank)
                1 -> getString(R.string.stylish_tab_fonts)
                else -> getString(R.string.stylish_tab_emoji)
            }
        }.attach()
    }

}
