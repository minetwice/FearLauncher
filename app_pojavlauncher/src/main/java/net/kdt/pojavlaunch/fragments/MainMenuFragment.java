package net.kdt.pojavlaunch.fragments;

import static net.kdt.pojavlaunch.Tools.openPath;
import static net.kdt.pojavlaunch.Tools.shareLog;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.LayoutInflater;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.EditText;
import android.graphics.Color;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.PopupMenu;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.kdt.mcgui.mcVersionSpinner;

import net.kdt.pojavlaunch.CustomControlsActivity;
import com.fearlauncher.fear.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.authenticator.accounts.Accounts;
import net.kdt.pojavlaunch.authenticator.accounts.MinecraftAccount;
import net.kdt.pojavlaunch.contracts.OpenDocumentWithExtension;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.progresskeeper.TaskCountListener;
import net.kdt.pojavlaunch.utils.FileUtils;

import java.io.File;

public class MainMenuFragment extends Fragment {
    public static final String TAG = "MainMenuFragment";

    private static final String[] CHAT_MESSAGES = {
        "⏽ [SYSTEM] Boot sequence initialized successfully.",
        "⎈ [SYSTEM] Active rendering pipeline: FEAR CORE.",
        "⛋ [SYSTEM] Checking hardware specifications: OK.",
        "⚙ [CORE] JRE execution parameters: LOCKED.",
        "⚡ [CORE] Mesa driver emulation layer: ACTIVE.",
        "🖴 [CORE] Memory allocation optimization: LOCKED.",
        "🛡 [GPU] Context wrapper glMemoryBarrier: SAFE.",
        "✦ [GPU] Nearest-neighbor texture scaling: ACTIVE.",
        "🖧 [NET] Local metadata server proxy running on 25599.",
        "🗝 [NET] Handshaking Yggdrasil API textures: OK.",
        "🎮 [INPUT] Virtual touch controller layout: LOADED.",
        "⇗ [INPUT] Mouse pointer acceleration speed: OPTIMIZED.",
        "📡 [SYSTEM] Telemetry services: STANDBY."
    };

    private android.animation.ValueAnimator mHeadRotationAnimator;
    private android.animation.ValueAnimator mBodyRotationAnimator;
    private android.animation.ValueAnimator mColorCycleAnimator;
    private int mCharacterPose = com.kdt.mcgui.MinecraftSkinView.POSE_STANDING;

    private android.animation.ValueAnimator mBodyBobAnimator;
    private android.animation.ValueAnimator mSkinRotationAnimator;
    private android.os.Handler mChatBubbleHandler;
    private java.lang.Runnable mChatBubbleRunnable;

    // Custom continuous looping advancement announcements (Step 3)
    private int mAnnouncementIndex = 0;
    private android.os.Handler mAnnouncementHandler;
    private java.lang.Runnable mAnnouncementRunnable;

    private mcVersionSpinner mVersionSpinner;
    private TextView mAccountName;
    private View mRootView;
    private TextView mAccountTypeLabel;
    private TextView mVersionText;

    // Display views for the new layout
    private TextView mAccountNameDisplay;
    private TextView mVersionTextDisplay;

    private final ActivityResultLauncher<Object> mModInstallerLauncher =
            registerForActivityResult(new OpenDocumentWithExtension("jar"), (data) -> {
                if (data != null) Tools.launchModInstaller(requireContext(), data);
            });

    private Runnable mRefreshSkinPaneRunnable = null;

    private final ActivityResultLauncher<String> mSkinPickerLauncher =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.GetContent(), (uri) -> {
                if (uri != null) {
                    try {
                        java.io.InputStream inputStream = requireContext().getContentResolver().openInputStream(uri);
                        if (inputStream != null) {
                            File skinsDir = new File(Tools.DIR_GAME_HOME, "skins");
                            if (!skinsDir.exists()) skinsDir.mkdirs();

                            String filename = "custom_skin_" + System.currentTimeMillis() + ".png";
                            File destFile = new File(skinsDir, filename);
                            java.io.FileOutputStream outputStream = new java.io.FileOutputStream(destFile);
                            byte[] buffer = new byte[1024];
                            int read;
                            while ((read = inputStream.read(buffer)) != -1) {
                                outputStream.write(buffer, 0, read);
                            }
                            outputStream.close();
                            inputStream.close();

                            android.content.SharedPreferences prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(requireContext());
                            // FEAR: the slim (Alex) model is forced for every skin - the
                            // classic model stretches a slim skin and samples unused pixels.
                            prefs.edit()
                                    .putString("active_skin_path", destFile.getAbsolutePath())
                                    .putBoolean("active_skin_is_alex", true)
                                    .apply();

                            Toast.makeText(requireContext(), "Skin imported and set as active!", Toast.LENGTH_SHORT).show();

                            if (mRefreshSkinPaneRunnable != null) {
                                mRefreshSkinPaneRunnable.run();
                            }
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(requireContext(), "Failed to import skin: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                }
            });

    private final TaskCountListener mPlayStateListener = (taskCount) -> {
        Tools.runOnUiThread(() -> {
            View view = getView();
            if (view != null) {
                View playButton = view.findViewById(R.id.play_button);
                if (playButton instanceof com.kdt.mcgui.MineButton) {
                    com.kdt.mcgui.MineButton mb = (com.kdt.mcgui.MineButton) playButton;
                    if (taskCount > 0) {
                        mb.setText("LAUNCHING...");
                        mb.setEnabled(false);
                        mb.setAlpha(0.6f);
                    } else {
                        mb.setText("PLAY");
                        mb.setEnabled(true);
                        mb.setAlpha(1.0f);
                    }
                }
            }
        });
        return false;
    };

    public MainMenuFragment() {
        super(R.layout.fragment_launcher);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        mRootView = view;

        // Auto sync active skin to Minecraft resource packs on boot (Step 2)
        try {
            android.content.SharedPreferences prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(requireContext());
            syncSkinToMinecraftResourcePack(requireContext(), prefs.getString("active_skin_path", "steve"));
        } catch (Exception e) {
            e.printStackTrace();
        }

        // Logic bindings (invisible dummies)
        mAccountName      = view.findViewById(R.id.account_name);
        mAccountTypeLabel = view.findViewById(R.id.account_type_label);
        mVersionText      = view.findViewById(R.id.version_text);

        // Display bindings
        mAccountNameDisplay = view.findViewById(R.id.account_name_display);
        mVersionTextDisplay = view.findViewById(R.id.version_text_display);

        // Buttons
        View playButton          = view.findViewById(R.id.play_button);
        bindUiToggle(view);
        bindSkinViewer(view);

        View hamburgerBtn        = view.findViewById(R.id.hamburger_menu_icon);
        bindHomeBackground(view);
        View editBtnMain         = view.findViewById(R.id.edit_profile_button_main);
        View settingsBtnMain     = view.findViewById(R.id.settings_button_main);
        View headerAvatarCard    = view.findViewById(R.id.header_avatar_card);
        View headerNotificationBtn = view.findViewById(R.id.header_notification_btn);
        mVersionSpinner          = view.findViewById(R.id.mc_version_spinner);

        // Refresh UI
        refreshAccountUI();
        updateVersionText();

        if (playButton != null) {
            playButton.setOnClickListener(v -> handlePlayButton());
        }

        // dashboard play button and the account bar at the top right
        View dashPlay = view.findViewById(R.id.fear_dash_play);
        if (dashPlay != null) dashPlay.setOnClickListener(v -> handlePlayButton());

        // FEAR sidebar: the six entries on the left rail
        View sidePlayer = view.findViewById(R.id.fear_btn_player);
        if (sidePlayer != null) sidePlayer.setOnClickListener(v -> {
            v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
            net.kdt.pojavlaunch.SoundManager.playClick();
            if (mVersionSpinner != null) mVersionSpinner.openProfileEditor(requireActivity());
        });

        View sideAccount = view.findViewById(R.id.fear_btn_account);
        if (sideAccount != null) sideAccount.setOnClickListener(v -> {
            v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
            net.kdt.pojavlaunch.SoundManager.playClick();
            openAccountManager();
        });

        View sideController = view.findViewById(R.id.fear_btn_controller);
        if (sideController != null) sideController.setOnClickListener(v -> {
            v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
            net.kdt.pojavlaunch.SoundManager.playClick();
            startActivity(new Intent(requireContext(), CustomControlsActivity.class));
        });

        View sideSettings = view.findViewById(R.id.fear_btn_settings);
        if (sideSettings != null) sideSettings.setOnClickListener(v -> {
            v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
            net.kdt.pojavlaunch.SoundManager.playClick();
            openCommandDashboard();
        });

        View sideExit = view.findViewById(R.id.fear_btn_exit);
        if (sideExit != null) sideExit.setOnClickListener(v -> {
            v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
            requireActivity().finish();
        });

        View sideDiscord = view.findViewById(R.id.fear_btn_discord);
        if (sideDiscord != null) sideDiscord.setOnClickListener(v -> {
            v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://discord.gg/fearlauncher")));
            } catch (Exception ignored) {}
        });

        View sideTelegram = view.findViewById(R.id.fear_btn_telegram);
        if (sideTelegram != null) sideTelegram.setOnClickListener(v -> {
            v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://t.me/fearlauncher")));
            } catch (Exception ignored) {}
        });

        if (editBtnMain != null) {
            editBtnMain.setOnClickListener(v -> {
                v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();
                if (mVersionSpinner != null)
                    mVersionSpinner.openProfileEditor(requireActivity());
            });
        }

        if (settingsBtnMain != null) {
            settingsBtnMain.setOnClickListener(v -> {
                v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();
                openCommandDashboard();
            });
        }

        if (headerAvatarCard != null) {
            headerAvatarCard.setOnClickListener(v -> {
                v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();
                openCommandDashboard(); // Open configuration center showing Accounts (or other tabs)
            });
        }

        View headerAccountHubBtn = view.findViewById(R.id.header_account_hub_btn);
        if (headerAccountHubBtn != null) {
            headerAccountHubBtn.setOnClickListener(v -> {
                v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();
                openAccountManager();
            });
        }

        if (headerNotificationBtn != null) {
            headerNotificationBtn.setOnClickListener(v -> {
                v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();
                if (requireActivity() instanceof net.kdt.pojavlaunch.LauncherActivity) {
                    com.kdt.mcgui.ProgressLayout pl = ((net.kdt.pojavlaunch.LauncherActivity) requireActivity()).getProgressLayout();
                    if (pl != null) {
                        pl.setVisibility(View.VISIBLE);
                        pl.onClick(pl);
                    }
                } else {
                    Toast.makeText(requireContext(), "NO NEW NOTIFICATIONS ACTIVE.", Toast.LENGTH_SHORT).show();
                }
            });
        }

        // FEAR: the shard/beam intro overlay is gone - no second animation after the video.
        loadInstanceCarousel(view);
        bindSocialButtons(view);

        // Universal press bounce animation (FEAR UI)
        android.view.View.OnTouchListener bounceFx = (v2, ev) -> {
            if (ev.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                v2.animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).start();
            } else if (ev.getAction() == android.view.MotionEvent.ACTION_UP || ev.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
                v2.animate().scaleX(1f).scaleY(1f).setDuration(170)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(2.4f)).start();
            }
            return false;
        };
        View trayScroller = view.findViewById(R.id.tray_container);
        if (trayScroller instanceof android.view.ViewGroup) {
            android.view.ViewGroup trayVg = (android.view.ViewGroup) trayScroller;
            for (int bi = 0; bi < trayVg.getChildCount(); bi++) {
                trayVg.getChildAt(bi).setOnTouchListener(bounceFx);
            }
        }
        android.view.View playFx = view.findViewById(R.id.play_button);
        if (playFx != null) playFx.setOnTouchListener(bounceFx);

        // Sliding Drawer (settings_tray) bindings and trigger logic
        View settingsTray = view.findViewById(R.id.settings_tray);
        if (settingsTray != null) {
            // The shell is fully transparent now - the rows are the only thing drawn.
            settingsTray.setBackground(null);
            View trayContainer = view.findViewById(R.id.tray_container);
            if (trayContainer != null) trayContainer.setBackground(null);
        }

        // Sidebar icons are colourless - they would otherwise pick up the red accent
        // through @color/icon_outline_color. Tint the drawables white directly.
        for (int trayIconId : new int[]{
                R.id.tray_installations_btn, R.id.tray_jar_btn, R.id.tray_controls_btn,
                R.id.tray_more_btn, R.id.tray_manager_btn, R.id.tray_logs_btn,
                R.id.tray_about_btn}) {
            View row = view.findViewById(trayIconId);
            if (!(row instanceof android.widget.TextView)) continue;
            for (android.graphics.drawable.Drawable d
                    : ((android.widget.TextView) row).getCompoundDrawables()) {
                if (d != null) d.setTint(0xFFFFFFFF);
            }
        }

        // Selection bar: moves on touch, starts on Installations.
        final int[] trayRowIds = {R.id.tray_installations_btn, R.id.tray_jar_btn,
                R.id.tray_controls_btn, R.id.tray_manager_btn, R.id.tray_more_btn,
                R.id.tray_logs_btn, R.id.tray_about_btn};
        for (int id : trayRowIds) {
            View row = view.findViewById(id);
            if (row == null) continue;
            row.setOnTouchListener((vv, ev) -> {
                if (ev.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                    markTrayActive(view, id);
                }
                return false;
            });
        }
        markTrayActive(view, R.id.tray_installations_btn);
        if (hamburgerBtn != null && settingsTray != null) {
            hamburgerBtn.setOnClickListener(v -> {
                v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();

                if (settingsTray.getVisibility() != View.VISIBLE) {
                    settingsTray.setVisibility(View.VISIBLE);
                    settingsTray.setLayerType(View.LAYER_TYPE_HARDWARE, null);
                    // fade + slide in together
                    settingsTray.setTranslationX(-46f * getResources().getDisplayMetrics().density);
                    settingsTray.setAlpha(0f);
                    settingsTray.animate()
                            .translationX(0f).alpha(1f).setDuration(280)
                            .setInterpolator(new android.view.animation.DecelerateInterpolator())
                            .withEndAction(() -> settingsTray.setLayerType(View.LAYER_TYPE_NONE, null))
                            .start();
                    setHamburgerState(hamburgerBtn, true);
                    animateTrayRows(settingsTray, true);
                    bindPerformanceStats(view);
                } else {
                    collapseTray(settingsTray);
                }
            });
        }

        // Drawer Operations Click Listeners - just the main entries
        View trayInstallations = view.findViewById(R.id.tray_installations_btn);
        if (trayInstallations != null) {
            trayInstallations.setOnClickListener(v -> {
                v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();
                collapseTray(settingsTray);
                Bundle dash = new Bundle();
                dash.putString("mode", "addon");
                dash.putString("initial_category", "mods");
                Tools.swapFragment(requireActivity(), SearchModFragment.class, SearchModFragment.TAG, dash);
            });
        }

        // Add account, right at the top of the home screen
        View addAccount = view.findViewById(R.id.add_account_btn);
        if (addAccount != null) {
            addAccount.setOnClickListener(v -> {
                v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();
                Tools.swapFragment(requireActivity(), FearAuthFragment.class, FearAuthFragment.TAG, null);
            });
        }

        View trayManager = view.findViewById(R.id.tray_manager_btn);
        if (trayManager != null) {
            trayManager.setOnClickListener(v -> {
                v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();
                collapseTray(settingsTray);
                Tools.swapFragment(requireActivity(), FearManagerFragment.class, FearManagerFragment.TAG, null);
            });
        }

        View trayLogs = view.findViewById(R.id.tray_logs_btn);
        if (trayLogs != null) {
            trayLogs.setOnClickListener(v -> {
                v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();
                collapseTray(settingsTray);
                shareLog(requireContext());
            });
        }

        View trayJar = view.findViewById(R.id.tray_jar_btn);
        if (trayJar != null) {
            trayJar.setOnClickListener(v -> {
                v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();
                collapseTray(settingsTray);
                // Pick a .jar off the device and run it as an installer.
                mModInstallerLauncher.launch(null);
            });
        }

        View trayControls = view.findViewById(R.id.tray_controls_btn);
        if (trayControls != null) {
            trayControls.setOnClickListener(v -> {
                v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();
                collapseTray(settingsTray);
                startActivity(new Intent(requireContext(), CustomControlsActivity.class));
            });
        }

        View trayMore = view.findViewById(R.id.tray_more_btn);
        if (trayMore != null) {
            trayMore.setOnClickListener(v -> {
                v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();
                collapseTray(settingsTray);
                Tools.swapFragment(requireActivity(),
                        net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceFragment.class,
                        net.kdt.pojavlaunch.LauncherActivity.SETTING_FRAGMENT_TAG, null);
            });
        }

        View trayAbout = view.findViewById(R.id.tray_about_btn);
        if (trayAbout != null) {
            trayAbout.setOnClickListener(v -> {
                v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();
                collapseTray(settingsTray);
                Tools.swapFragment(requireActivity(), AboutFragment.class, AboutFragment.TAG, null);
            });
        }

        // Setup custom looping advancement announcements (Step 3)
        mAnnouncementHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        mAnnouncementRunnable = new java.lang.Runnable() {
            @Override
            public void run() {
                showAdvancementAnnouncement();
                mAnnouncementHandler.postDelayed(this, 20000); // Trigger every 20 seconds
            }
        };
        // Trigger first announcement after 5 seconds
        mAnnouncementHandler.postDelayed(mAnnouncementRunnable, 5000);

        // Apply theme color accents instantly upon creation (Step 3)
        applyThemeColors(view);

        // Monitor background tasks to update the Play button states
        ProgressKeeper.addTaskCountListener(mPlayStateListener, true);
    }

    private void playChallengeSound() {
        try {
            android.net.Uri notification = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION);
            android.media.Ringtone r = android.media.RingtoneManager.getRingtone(requireContext(), notification);
            r.play();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void showAdvancementAnnouncement() {
        if (getView() == null) return;
        View advToast = getView().findViewById(R.id.advancement_toast_layout);
        TextView advMsg = getView().findViewById(R.id.advancement_message);
        android.widget.ImageView advIcon = getView().findViewById(R.id.advancement_icon);
        if (advToast == null || advMsg == null) return;

        // Modulo 4 cycle of announcements (YouTube Twicefear, YouTube Hellzior, Discord Twicefear, Discord Hellzior)
        final int state = mAnnouncementIndex % 4;
        mAnnouncementIndex++;

        final String text;
        final String url;
        final boolean isDiscord;

        switch (state) {
            case 0:
                text = "Subscribe to twicefear";
                url = "https://youtube.com/@twicefear3?si=kg3P4rhdTFennJf_";
                isDiscord = false;
                break;
            case 1:
                text = "Subscribe to hellzior";
                url = "https://youtube.com/@hellzior01?si=EFIdj3J2JATCyP2k";
                isDiscord = false;
                break;
            case 2:
                text = "Join Twicefear's Discord";
                url = "https://discord.gg/b3uj4YPYAu";
                isDiscord = true;
                break;
            case 3:
            default:
                text = "Join Hellzior's Discord";
                url = "https://discord.gg/yjuax9fh5w";
                isDiscord = true;
                break;
        }

        advMsg.setText(text);
        if (advIcon != null) {
            advIcon.setImageResource(isDiscord ? R.drawable.ic_discord : R.drawable.ic_youtube_logo);
        }
        // Fear social display: Twicefear gets the blue banner with the blue-skin
        // 3D head, Hellzior the red banner with the white-skin head.
        final boolean twicefear = (state == 0 || state == 2);
        android.widget.ImageView advHead = getView().findViewById(R.id.advancement_head);
        if (advHead != null) {
            // Hellzior -> blue design, Twicefear -> red design.
            advHead.setImageResource(twicefear ? R.drawable.fear_head_white : R.drawable.fear_head_blue);
        }
        if (advToast != null) {
            advToast.setBackgroundResource(twicefear ? R.drawable.fear_display_red : R.drawable.fear_display_blue);
        }

        // Position it completely off-screen to start BEFORE making it visible (prevents static flicker)
        float startX = advToast.getWidth() > 0 ? advToast.getWidth() + 200f : 1000f;
        advToast.setTranslationX(startX);
        advToast.setVisibility(View.VISIBLE);

        // Slide in animation with OvershootInterpolator for premium bouncy touch
        advToast.animate()
                .translationX(0f)
                .setDuration(800)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f))
                .withEndAction(() -> {
                    // Silent display as requested - no notification sound trigger

                    // Set click listener to open the correct YouTube channel or Discord link
                    advToast.setOnClickListener(v -> {
                        v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                        net.kdt.pojavlaunch.SoundManager.playClick();
                        try {
                            Intent intent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url));
                            startActivity(intent);
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    });

                    // Slide out after 5 seconds
                    advToast.postDelayed(() -> {
                        if (getView() == null) return;
                        advToast.animate()
                                .translationX(startX)
                                .setDuration(600)
                                .withEndAction(() -> advToast.setVisibility(View.GONE))
                                .start();
                    }, 5000);
                })
                .start();
    }

    private void updateMineButtonsInView(View view, int primaryColor, int themeIndex) {
        if (view instanceof com.kdt.mcgui.MineButton) {
            com.kdt.mcgui.MineButton btn = (com.kdt.mcgui.MineButton) view;
            if (btn.getBackground() != null) {
                if (themeIndex == 0) {
                    btn.getBackground().clearColorFilter();
                } else {
                    btn.getBackground().setColorFilter(new android.graphics.PorterDuffColorFilter(primaryColor, android.graphics.PorterDuff.Mode.SRC_ATOP));
                }
            }
        } else if (view != null && view.getBackground() instanceof android.graphics.drawable.GradientDrawable) {
            // Programmatically update borders/strokes of any container panel, dialog card, or edit field to theme accents (Step 4)
            android.graphics.drawable.GradientDrawable gd = (android.graphics.drawable.GradientDrawable) view.getBackground();
            gd.setStroke((int)view.getResources().getDimension(R.dimen._1sdp), primaryColor);
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                updateMineButtonsInView(vg.getChildAt(i), primaryColor, themeIndex);
            }
        }
    }

    private int getDarkerShade(int color) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(color, hsv);
        hsv[2] *= 0.45f; // Reduce value/brightness to make a perfect secondary dark gradient counterpart
        return android.graphics.Color.HSVToColor(hsv);
    }

    private void applyThemeColors(View view) {
        if (view == null || getContext() == null) return;

        android.content.SharedPreferences prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(requireContext());
        // Default to beautiful custom red/cyber-red ARGB color value (#FFFF003C)
        int primaryColor = prefs.getInt("launcher_theme_color_v2", 0xFF4D9BFF);
        int secondaryColor = getDarkerShade(primaryColor);
        int bgAnimType = prefs.getInt("launcher_bg_animation", 0);

        // 1. Tint BackgroundAnimationView and apply the correct animation mode (from the 15 Intense styles)
        View animBgHolder = view.findViewById(R.id.background_animation_view);
        if (animBgHolder instanceof com.kdt.mcgui.BackgroundAnimationView) {
            com.kdt.mcgui.BackgroundAnimationView animBgView = (com.kdt.mcgui.BackgroundAnimationView) animBgHolder;
            animBgView.setAnimationType(bgAnimType);
            animBgView.setThemeColors(primaryColor, secondaryColor);
        }

        // 2. Tint hero Play Button with the active gradient
        View playBtn = view.findViewById(R.id.play_button);
        if (playBtn != null) {
            android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { secondaryColor, primaryColor }
            );
            gd.setCornerRadius(view.getResources().getDimension(R.dimen._8sdp));
            gd.setStroke((int)view.getResources().getDimension(R.dimen._1sdp), primaryColor);
            playBtn.setBackground(gd);
        }

        // 3. Tint the advancement board border programmatically if it's visible
        View advToast = view.findViewById(R.id.advancement_toast_layout);
        if (advToast != null && advToast.getBackground() instanceof android.graphics.drawable.GradientDrawable) {
            android.graphics.drawable.GradientDrawable advBg = (android.graphics.drawable.GradientDrawable) advToast.getBackground();
            advBg.setStroke((int)view.getResources().getDimension(R.dimen._1sdp), primaryColor);
        }

        // 4. Recursively scan the active view hierarchy and apply theme colors instantly to all MineButtons and borders (Step 2 & 4)
        updateMineButtonsInView(view, primaryColor, 1);
    }

    private void openThemeCustomizerDialog() {
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setView(R.layout.dialog_customize_theme)
                .create();

        dialog.setOnShowListener(dialogInterface -> {
            com.kdt.mcgui.ColorWheelView colorWheel = dialog.findViewById(R.id.theme_color_wheel);

            View tabSelectColour = dialog.findViewById(R.id.tab_select_colour);
            View tabSelectAnimation = dialog.findViewById(R.id.tab_select_animation);
            View panelColorWorkspace = dialog.findViewById(R.id.panel_color_workspace);
            View panelAnimationWorkspace = dialog.findViewById(R.id.panel_animation_workspace);

            View btnClose = dialog.findViewById(R.id.btn_close_customizer);

            android.content.SharedPreferences prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(requireContext());

            // Bind Color Wheel drag/touch listener to instantly update and skin launcher in real-time (Step 3)
            if (colorWheel != null) {
                colorWheel.setOnColorSelectedListener(color -> {
                    prefs.edit().putInt("launcher_theme_color_v2", color).apply();
                    prefs.edit().putInt("launcher_theme_color", 1).apply(); // non-zero trigger for MineButton tints
                    applyThemeColors(mRootView);
                });
            }

            // Tab Switching Navigation Logic (Step 3)
            if (tabSelectColour != null && tabSelectAnimation != null && panelColorWorkspace != null && panelAnimationWorkspace != null) {
                tabSelectColour.setOnClickListener(v -> {
                    v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                    net.kdt.pojavlaunch.SoundManager.playClick();
                    panelColorWorkspace.setVisibility(View.VISIBLE);
                    panelAnimationWorkspace.setVisibility(View.GONE);
                });

                tabSelectAnimation.setOnClickListener(v -> {
                    v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                    net.kdt.pojavlaunch.SoundManager.playClick();
                    panelColorWorkspace.setVisibility(View.GONE);
                    panelAnimationWorkspace.setVisibility(View.VISIBLE);
                });
            }

            // Bind the 15 Intense Background Animation Options (Step 4)
            int[] animIds = {
                R.id.anim_opt_0, R.id.anim_opt_1, R.id.anim_opt_2, R.id.anim_opt_3, R.id.anim_opt_4,
                R.id.anim_opt_5, R.id.anim_opt_6, R.id.anim_opt_7, R.id.anim_opt_8, R.id.anim_opt_9,
                R.id.anim_opt_10, R.id.anim_opt_11, R.id.anim_opt_12, R.id.anim_opt_13, R.id.anim_opt_14
            };

            for (int i = 0; i < animIds.length; i++) {
                final int animIdx = i;
                View animOpt = dialog.findViewById(animIds[i]);
                if (animOpt != null) {
                    animOpt.setOnClickListener(v -> {
                        v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                        net.kdt.pojavlaunch.SoundManager.playClick();
                        prefs.edit().putInt("launcher_bg_animation", animIdx).apply();
                        applyThemeColors(mRootView);
                        Toast.makeText(requireContext(), "INTENSE ANIMATION ACTIVATED!", Toast.LENGTH_SHORT).show();
                    });
                }
            }

            if (btnClose != null) {
                btnClose.setOnClickListener(v -> {
                    v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                    net.kdt.pojavlaunch.SoundManager.playClick();
                    dialog.dismiss();
                });
            }
        });

        dialog.show();
    }

    private void openCreatorsInfoDialog() {
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setView(R.layout.dialog_creators_info)
                .create();

        dialog.setOnShowListener(dialogInterface -> {
            View btnTwicefear = dialog.findViewById(R.id.btn_yt_twicefear);
            View btnHellzior = dialog.findViewById(R.id.btn_yt_hellzior);
            View btnDiscordTwicefear = dialog.findViewById(R.id.btn_discord_twicefear);
            View btnDiscordHellzior = dialog.findViewById(R.id.btn_discord_hellzior);

            if (btnTwicefear != null) {
                btnTwicefear.setOnClickListener(v -> {
                    v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                    net.kdt.pojavlaunch.SoundManager.playClick();
                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://youtube.com/@twicefear3?si=kg3P4rhdTFennJf_"));
                        startActivity(intent);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                });
            }

            if (btnHellzior != null) {
                btnHellzior.setOnClickListener(v -> {
                    v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                    net.kdt.pojavlaunch.SoundManager.playClick();
                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://youtube.com/@hellzior01?si=EFIdj3J2JATCyP2k"));
                        startActivity(intent);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                });
            }

            if (btnDiscordTwicefear != null) {
                btnDiscordTwicefear.setOnClickListener(v -> {
                    v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                    net.kdt.pojavlaunch.SoundManager.playClick();
                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://discord.gg/b3uj4YPYAu"));
                        startActivity(intent);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                });
            }

            if (btnDiscordHellzior != null) {
                btnDiscordHellzior.setOnClickListener(v -> {
                    v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                    net.kdt.pojavlaunch.SoundManager.playClick();
                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://discord.gg/yjuax9fh5w"));
                        startActivity(intent);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                });
            }
        });

        dialog.show();
    }

    private void syncSkinToMinecraftResourcePack(Context context, String skinPath) {
        if (context == null) return;
        // The pack has to write the modern player texture paths and declare a format range
        // the game will actually accept, so the real work lives in FearSkinSync. This keeps
        // the preference bookkeeping that callers here still rely on.
        android.content.SharedPreferences prefs =
                androidx.preference.PreferenceManager.getDefaultSharedPreferences(context);
        if (skinPath != null && !"steve".equalsIgnoreCase(skinPath) && !"alex".equalsIgnoreCase(skinPath)) {
            // A real file was set active here: FEAR forces the slim model for every skin,
            // so a stale classic flag from an earlier selection is cleared.
            prefs.edit()
                    .putString("active_skin_path", skinPath)
                    .putBoolean("active_skin_is_alex", true)
                    .apply();
        } else if ("alex".equalsIgnoreCase(skinPath)) {
            prefs.edit().putBoolean("active_skin_is_alex", true).apply();
        } else if ("steve".equalsIgnoreCase(skinPath)) {
            prefs.edit().putBoolean("active_skin_is_alex", false).apply();
        }
        net.kdt.pojavlaunch.skins.FearSkinSync.syncPack(context);
    }

    private void copyFileStream(File src, File dst) throws java.io.IOException {
        try (java.io.InputStream in = new java.io.FileInputStream(src);
             java.io.OutputStream out = new java.io.FileOutputStream(dst)) {
            byte[] buf = new byte[1024];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
            }
        }
    }

    private void writeStringToFile(File file, String str) throws java.io.IOException {
        try (java.io.FileOutputStream fos = new java.io.FileOutputStream(file)) {
            fos.write(str.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    private String readStringFromFile(File file) {
        try (java.io.FileInputStream fis = new java.io.FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int readBytes = fis.read(data);
            return new String(data, 0, readBytes, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private void loadInstanceCarousel(View view) {
        android.widget.LinearLayout carousel = view.findViewById(R.id.homepage_instance_carousel);
        if (carousel == null) return;
        carousel.removeAllViews();
        try {
            net.kdt.pojavlaunch.instances.Instances data = net.kdt.pojavlaunch.instances.Instances.loadDisplay();
            for (int i = 0; i < data.list.size(); i++) {
                final net.kdt.pojavlaunch.instances.DisplayInstance di = data.list.get(i);
                android.view.View card = getLayoutInflater().inflate(R.layout.item_home_instance_card, carousel, false);
                android.widget.TextView name = card.findViewById(R.id.home_inst_name);
                android.widget.TextView ver = card.findViewById(R.id.home_inst_version);
                if (name != null) name.setText(di.name);
                if (ver != null) ver.setText(di.versionId);
                card.setBackgroundResource(i == data.selectedIndex ? R.drawable.theme_button_bg : R.drawable.premium_glass_black_bg);
                card.setOnClickListener(v3 -> {
                    v3.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                    net.kdt.pojavlaunch.SoundManager.playClick();
                    try { net.kdt.pojavlaunch.instances.Instances.setSelectedInstance(di); } catch (Throwable ignored) {}
                    for (int j = 0; j < carousel.getChildCount(); j++) {
                        carousel.getChildAt(j).setBackgroundResource(R.drawable.premium_glass_black_bg);
                    }
                    v3.setBackgroundResource(R.drawable.theme_button_bg);
                    android.widget.TextView vt = view.findViewById(R.id.version_text_display);
                    if (vt != null && di.versionId != null) vt.setText(di.versionId);
                });
                carousel.addView(card);
            }
        } catch (Throwable ignored) {}
    }

    private void bindSocialButtons(View view) {
        View discord = view.findViewById(R.id.social_discord_btn);
        if (discord != null) discord.setOnClickListener(v -> {
            try { startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://discord.gg/b3uj4YPYAu"))); } catch (Throwable ignored) {}
        });
        View tg = view.findViewById(R.id.social_youtube_btn);
        if (tg != null) tg.setOnClickListener(v -> {
            try { startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://youtube.com/@twicefear3"))); } catch (Throwable ignored) {}
        });
    }

    private final java.util.HashMap<Integer, com.kdt.mcgui.FearRowBgDrawable> mTrayRowBgs =
            new java.util.HashMap<>();

    /**
     * Stair animation: the rows come in one after another on open, and peel away
     * top-down on close.
     */
    private void animateTrayRows(View tray, boolean open) {
        if (tray == null) return;
        View c = tray.findViewById(R.id.tray_container);
        if (!(c instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup container = (android.view.ViewGroup) c;
        float dx = 46f * getResources().getDisplayMetrics().density;
        int n = container.getChildCount();
        for (int i = 0; i < n; i++) {
            View child = container.getChildAt(i);
            child.animate().cancel();
            if (open) {
                child.setAlpha(0f);
                child.setTranslationX(dx);
                child.animate().alpha(1f).translationX(0f)
                        .setStartDelay(i * 45L).setDuration(220)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator())
                        .start();
            } else {
                child.animate().alpha(0f).translationX(dx)
                        .setStartDelay(i * 28L).setDuration(150)
                        .setInterpolator(new android.view.animation.AccelerateInterpolator())
                        .start();
            }
        }
    }

    /** Draws the sidebar rows and moves the selection bar onto the given one. */
    private void markTrayActive(View root, int activeId) {
        if (root == null) return;
        int[] ids = {R.id.tray_installations_btn, R.id.tray_jar_btn, R.id.tray_controls_btn,
                R.id.tray_manager_btn, R.id.tray_more_btn, R.id.tray_logs_btn,
                R.id.tray_about_btn};
        for (int id : ids) {
            View v = root.findViewById(id);
            if (v == null) continue;
            com.kdt.mcgui.FearRowBgDrawable bg = mTrayRowBgs.get(id);
            if (bg == null) {
                bg = new com.kdt.mcgui.FearRowBgDrawable();
                bg.setMetrics(getResources().getDisplayMetrics().density);
                mTrayRowBgs.put(id, bg);
                v.setBackground(bg);
            }
            bg.setActive(id == activeId);
        }
    }

    /** Swaps the menu icon between its orange (shut) and blue (open) forms. */
    private void setHamburgerState(View hamburgerBtn, boolean open) {
        if (!(hamburgerBtn instanceof android.widget.ImageButton)) return;
        android.widget.ImageButton ib = (android.widget.ImageButton) hamburgerBtn;
        ib.setImageResource(open ? R.drawable.ic_menu_blue : R.drawable.ic_menu_orange);
        ib.setAlpha(0.35f);
        ib.animate().alpha(1f).setDuration(180).start();
    }

    private void collapseTray(View settingsTray) {
        if (settingsTray != null && settingsTray.getVisibility() == View.VISIBLE) {
            View hb = settingsTray.getRootView().findViewById(R.id.hamburger_menu_icon);
            setHamburgerState(hb, false);
            animateTrayRows(settingsTray, false);
            settingsTray.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            settingsTray.animate()
                    .translationX(-settingsTray.getWidth() - 24)
                    .alpha(0f)
                    .setDuration(220)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator())
                    .withEndAction(() -> {
                        settingsTray.setVisibility(View.GONE);
                        settingsTray.setAlpha(1f);
                        settingsTray.setLayerType(View.LAYER_TYPE_NONE, null);
                    }).start();
        }
    }

    private static boolean sSplashPlayed = false;

    private void playSplashIntro(View view) {
        if (sSplashPlayed) return;
        sSplashPlayed = true;
        android.widget.FrameLayout overlay = view.findViewById(R.id.splash_overlay);
        if (overlay == null) return;
        overlay.setVisibility(View.VISIBLE);
        overlay.setAlpha(1f);
        overlay.bringToFront();
        net.kdt.pojavlaunch.SoundManager.playClick();
        android.view.View logo = overlay.findViewById(R.id.splash_logo);
        android.view.View beam = overlay.findViewById(R.id.splash_beam);
        android.view.View title = overlay.findViewById(R.id.splash_title);
        android.view.View stage = overlay.findViewById(R.id.splash_stage);
        if (logo == null || beam == null || stage == null) return;
        float cx = overlay.getWidth() / 2f;
        float cy = overlay.getHeight() / 2f;
        int[] ids = {R.id.splash_shard_1, R.id.splash_shard_2, R.id.splash_shard_3, R.id.splash_shard_4};
        float[][] offs = {{-cx, -cy}, {cx, -cy}, {-cx, cy}, {cx, cy}};
        logo.setAlpha(0f); logo.setScaleX(0.6f); logo.setScaleY(0.6f);
        beam.setAlpha(0f); beam.setScaleX(0.1f);
        if (title != null) title.setAlpha(0f);
        android.view.animation.DecelerateInterpolator dec = new android.view.animation.DecelerateInterpolator();
        for (int i = 0; i < ids.length; i++) {
            android.view.View shard = overlay.findViewById(ids[i]);
            if (shard == null) continue;
            shard.setTranslationX(offs[i][0]); shard.setTranslationY(offs[i][1]); shard.setAlpha(1f);
            shard.animate().translationX(0f).translationY(0f).setDuration(1100).setStartDelay(i * 90L)
                    .setInterpolator(dec)
                    .withEndAction(() -> shard.animate().alpha(0f).setDuration(200).start())
                    .start();
        }
        logo.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(900).setStartDelay(850).setInterpolator(dec).start();
        overlay.postDelayed(() -> net.kdt.pojavlaunch.SoundManager.playShine(), 1650);
        beam.animate().alpha(1f).scaleX(1f).setDuration(260).setStartDelay(1650)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f))
                .withEndAction(() -> beam.animate().alpha(0f).setDuration(700).setStartDelay(750).start())
                .start();
        if (title != null) title.animate().alpha(1f).setDuration(500).setStartDelay(2050).start();
        overlay.animate().alpha(0f).setDuration(800).setStartDelay(3850)
                .withEndAction(() -> overlay.setVisibility(View.GONE)).start();
    }

    private void bindPerformanceStats(View root) {
        // System telemetry removed entirely as requested.
    }

    private String getFriendlyRendererName(String id) {
        if (id == null) return "HOLY GL4ES";
        String idLower = id.toLowerCase(java.util.Locale.US);
        if (idLower.contains("ltw")) return "LTW (GLES 3)";
        if (idLower.contains("fear")) return "FEAR ENGINE";
        if (idLower.contains("vulkan") || idLower.contains("zink")) return "ZINK (VULKAN)";
        if (idLower.contains("freedreno")) return "FREEDRENO (KGSL)";
        if (idLower.contains("angle")) return "ANGLE ENGINE";
        return "HOLY GL4ES";
    }

    private void openCommandDashboard() {
        openCommandDashboard(null);
    }

    private void openCommandDashboard(String defaultTab) {
        android.app.Dialog dialog = new android.app.Dialog(requireContext(), android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog.setContentView(R.layout.dialog_premium_settings_dashboard);

        View backBtn = dialog.findViewById(R.id.dash_back_btn);
        View doneBtn = dialog.findViewById(R.id.dash_done_btn);

        backBtn.setOnClickListener(v2 -> {
            v2.playSoundEffect(android.view.SoundEffectConstants.CLICK);
            net.kdt.pojavlaunch.SoundManager.playClick();
            dialog.dismiss();
        });
        doneBtn.setOnClickListener(v2 -> {
            v2.playSoundEffect(android.view.SoundEffectConstants.CLICK);
            net.kdt.pojavlaunch.SoundManager.playClick();
            dialog.dismiss();
        });

        // Navigation buttons inside the left rail
        Button navSettings = dialog.findViewById(R.id.dash_nav_settings);
        Button navExecute = dialog.findViewById(R.id.dash_nav_execute);
        Button navAccount = dialog.findViewById(R.id.dash_nav_account);
        Button navControls = dialog.findViewById(R.id.dash_nav_controls);
        Button navModpacks = dialog.findViewById(R.id.dash_nav_modpacks);
        Button navAddons = dialog.findViewById(R.id.dash_nav_addons);
        Button navLogs = dialog.findViewById(R.id.dash_nav_logs);
        Button navInfo = dialog.findViewById(R.id.dash_nav_info);

        android.widget.FrameLayout rightPane = dialog.findViewById(R.id.dash_content_pane);

        java.lang.Runnable resetNavButtons = () -> {
            navSettings.setBackgroundResource(R.drawable.premium_glass_black_bg);
            navSettings.setTextColor(0xFFFFFFFF);
            navExecute.setBackgroundResource(R.drawable.premium_glass_black_bg);
            navExecute.setTextColor(0xFFFFFFFF);
            navAccount.setBackgroundResource(R.drawable.premium_glass_black_bg);
            navAccount.setTextColor(0xFFFFFFFF);
            navControls.setBackgroundResource(R.drawable.premium_glass_black_bg);
            navControls.setTextColor(0xFFFFFFFF);
            if (navModpacks != null) {
                navModpacks.setBackgroundResource(R.drawable.premium_glass_black_bg);
                navModpacks.setTextColor(0xFFFFFFFF);
            }
            if (navAddons != null) {
                navAddons.setBackgroundResource(R.drawable.premium_glass_black_bg);
                navAddons.setTextColor(0xFFFFFFFF);
            }
            navLogs.setBackgroundResource(R.drawable.premium_glass_black_bg);
            navLogs.setTextColor(0xFFFFFFFF);
            if (navInfo != null) {
                navInfo.setBackgroundResource(R.drawable.premium_glass_black_bg);
                navInfo.setTextColor(0xFFFFFFFF);
            }
        };

        // SPLIT-PANE 1: SETTINGS ENGINE
        navSettings.setOnClickListener(v2 -> {
            v2.playSoundEffect(android.view.SoundEffectConstants.CLICK);
            net.kdt.pojavlaunch.SoundManager.playClick();
            resetNavButtons.run();
            navSettings.setBackgroundResource(R.drawable.theme_button_bg);
            navSettings.setTextColor(0xFFFFFFFF);

            // Inflate options inside the right pane container dynamically
            rightPane.removeAllViews();
            View configView = dialog.getLayoutInflater().inflate(R.layout.dialog_mod_filters, rightPane, false);
            TextView titleV = configView.findViewById(R.id.search_mod_selected_mc_version_textview);
            Button mcVerBtn = configView.findViewById(R.id.search_mod_mc_version_button);
            Button applyBtn = configView.findViewById(R.id.search_mod_apply_filters);
            if (applyBtn != null) {
                applyBtn.setText("OPEN CONFIGURATIONS");
                applyBtn.setOnClickListener(vConfig -> {
                    dialog.dismiss();
                    Tools.swapFragment(requireActivity(), CustomSettingsFragment.class, CustomSettingsFragment.TAG, null);
                });
            }
            rightPane.addView(configView);
        });

        // SPLIT-PANE 2: RUN EXECUTABLE
        navExecute.setOnClickListener(v2 -> {
            v2.playSoundEffect(android.view.SoundEffectConstants.CLICK);
            net.kdt.pojavlaunch.SoundManager.playClick();
            resetNavButtons.run();
            navExecute.setBackgroundResource(R.drawable.theme_button_bg);
            navExecute.setTextColor(0xFFFFFFFF);

            rightPane.removeAllViews();
            LinearLayout execLayout = new LinearLayout(requireContext());
            execLayout.setOrientation(LinearLayout.VERTICAL);
            execLayout.setPadding(16, 16, 16, 16);
            execLayout.setGravity(android.view.Gravity.CENTER);

            Button launchBtn = new Button(requireContext());
            launchBtn.setText("LAUNCH INSTALLER (.JAR)");
            launchBtn.setBackgroundResource(R.drawable.theme_button_bg);
            launchBtn.setTextColor(0xFFFFFFFF);
            launchBtn.setPadding(24, 12, 24, 12);
            launchBtn.setOnClickListener(vLaunch -> {
                dialog.dismiss();
                runInstallerWithConfirmation();
            });

            execLayout.addView(launchBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            rightPane.addView(execLayout);
        });

        // SPLIT-PANE 4: ACCOUNT HUB (Microsoft & Local Offline login panels side-by-side with profile management)
        navAccount.setOnClickListener(v2 -> {
            v2.playSoundEffect(android.view.SoundEffectConstants.CLICK);
            net.kdt.pojavlaunch.SoundManager.playClick();
            resetNavButtons.run();
            navAccount.setBackgroundResource(R.drawable.theme_button_bg);
            navAccount.setTextColor(0xFFFFFFFF);

            rightPane.removeAllViews();
            LayoutInflater inflater = LayoutInflater.from(requireContext());
            View accountHubView = inflater.inflate(R.layout.premium_account_hub_pane, rightPane, false);

            RecyclerView recyclerView = accountHubView.findViewById(R.id.account_list);
            View emptyState = accountHubView.findViewById(R.id.empty_account_state);
            EditText inputUsername = accountHubView.findViewById(R.id.local_username_input);
            TextView errorText = accountHubView.findViewById(R.id.local_error_text);
            View cardMs = accountHubView.findViewById(R.id.card_type_ms);
            View cardMojang = accountHubView.findViewById(R.id.card_type_mojang);
            View cardLocal = accountHubView.findViewById(R.id.card_type_local);
            Button btnAddAccount = accountHubView.findViewById(R.id.btn_add_account);
            Button btnSwitchAccount = accountHubView.findViewById(R.id.btn_switch_account);
            View troubleLink = accountHubView.findViewById(R.id.trouble_logging_in);

            if (troubleLink != null) {
                troubleLink.setOnClickListener(v -> {
                    Toast.makeText(requireContext(), "Microsoft account migration is required for online play.", Toast.LENGTH_LONG).show();
                });
            }

            final java.util.List<net.kdt.pojavlaunch.authenticator.accounts.MinecraftAccount>[] accountListWrapper = new java.util.List[] { new java.util.ArrayList<>() };
            final net.kdt.pojavlaunch.authenticator.accounts.MinecraftAccount[] selectedAccWrapper = new net.kdt.pojavlaunch.authenticator.accounts.MinecraftAccount[] { null };
            final net.kdt.pojavlaunch.authenticator.AuthType[] selectedAuthType = new net.kdt.pojavlaunch.authenticator.AuthType[] { net.kdt.pojavlaunch.authenticator.AuthType.MICROSOFT };

            java.lang.Runnable loadAccountsList = () -> {
                accountListWrapper[0].clear();
                try {
                    accountListWrapper[0].addAll(net.kdt.pojavlaunch.authenticator.accounts.Accounts.load().accounts);
                } catch (Exception e) {
                    e.printStackTrace();
                }
                if (emptyState != null) {
                    emptyState.setVisibility(accountListWrapper[0].isEmpty() ? View.VISIBLE : View.GONE);
                }
            };

            loadAccountsList.run();
            net.kdt.pojavlaunch.authenticator.accounts.MinecraftAccount currentActive = net.kdt.pojavlaunch.authenticator.accounts.Accounts.getCurrent();
            selectedAccWrapper[0] = currentActive;

            class HubAdapter extends RecyclerView.Adapter<HubAdapter.VH> {
                @NonNull
                @Override
                public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                    return new VH(inflater.inflate(R.layout.item_account, parent, false));
                }

                @Override
                public void onBindViewHolder(@NonNull VH h, int position) {
                    net.kdt.pojavlaunch.authenticator.accounts.MinecraftAccount acc = accountListWrapper[0].get(position);
                    h.username.setText(acc.username);

                    String typeLabel = "Local";
                    if (acc.authType != null) {
                        switch (acc.authType) {
                            case MICROSOFT: typeLabel = "Microsoft"; break;
                            case CRAFTYN_MC:typeLabel = "CraftynMC"; break;
                            default:        typeLabel = "Local";     break;
                        }
                    }
                    h.type.setText(typeLabel);

                    boolean isListSelected = selectedAccWrapper[0] != null && selectedAccWrapper[0].mSaveLocation != null
                            && acc.mSaveLocation != null
                            && selectedAccWrapper[0].mSaveLocation.getName().equals(acc.mSaveLocation.getName());

                    if (isListSelected) {
                        h.itemView.setBackgroundResource(R.drawable.premium_auth_type_card_bg);
                    } else {
                        h.itemView.setBackgroundResource(R.drawable.premium_glass_black_bg);
                    }

                    boolean isCurrentActive = currentActive != null && currentActive.mSaveLocation != null
                            && acc.mSaveLocation != null
                            && currentActive.mSaveLocation.getName().equals(currentActive.mSaveLocation.getName()); // fix compare always true, we compare acc to active!

                    isCurrentActive = currentActive != null && currentActive.mSaveLocation != null
                            && acc.mSaveLocation != null
                            && currentActive.mSaveLocation.getName().equals(acc.mSaveLocation.getName());

                    if (isCurrentActive) {
                        h.statusText.setText("Active");
                        h.statusText.setTextColor(Color.parseColor("#FF4D4D"));
                        h.statusDot.setBackgroundColor(Color.parseColor("#FF4D4D"));
                    } else {
                        h.statusText.setText(typeLabel);
                        h.statusText.setTextColor(Color.parseColor("#80FFFFFF"));
                        h.statusDot.setBackgroundColor(Color.parseColor("#80FFFFFF"));
                    }

                    h.itemView.setOnClickListener(v -> {
                        selectedAccWrapper[0] = acc;
                        notifyDataSetChanged();
                    });

                    h.deleteBtn.setOnClickListener(v -> {
                        PopupMenu popup = new PopupMenu(v.getContext(), h.deleteBtn);
                        popup.getMenu().add("Delete");
                        popup.setOnMenuItemClickListener(item -> {
                            if ("Delete".equals(item.getTitle())) {
                                try {
                                    net.kdt.pojavlaunch.authenticator.accounts.Accounts.delete(acc);
                                    loadAccountsList.run();
                                    notifyDataSetChanged();
                                    if (selectedAccWrapper[0] != null && selectedAccWrapper[0].mSaveLocation != null
                                            && acc.mSaveLocation != null
                                            && selectedAccWrapper[0].mSaveLocation.getName().equals(acc.mSaveLocation.getName())) {
                                        selectedAccWrapper[0] = null;
                                    }
                                    refreshAccountUI();
                                    Toast.makeText(requireContext(), "Account removed", Toast.LENGTH_SHORT).show();
                                } catch (Exception e) {
                                    e.printStackTrace();
                                }
                            }
                            return true;
                        });
                        popup.show();
                    });
                }

                @Override public int getItemCount() { return accountListWrapper[0].size(); }

                class VH extends RecyclerView.ViewHolder {
                    TextView username, type, statusText;
                    View statusDot, deleteBtn;
                    VH(@NonNull View v) {
                        super(v);
                        username   = v.findViewById(R.id.account_username);
                        type       = v.findViewById(R.id.account_type);
                        statusText = v.findViewById(R.id.account_status_text);
                        statusDot  = v.findViewById(R.id.account_status_dot);
                        deleteBtn  = v.findViewById(R.id.account_delete_btn);
                    }
                }
            }

            HubAdapter adapter = new HubAdapter();
            if (recyclerView != null) {
                recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
                recyclerView.setAdapter(adapter);
            }

            java.lang.Runnable updateAuthUI = () -> {
                if (cardMs != null) cardMs.setSelected(selectedAuthType[0] == net.kdt.pojavlaunch.authenticator.AuthType.MICROSOFT);
                if (cardMojang != null) cardMojang.setSelected(selectedAuthType[0] == net.kdt.pojavlaunch.authenticator.AuthType.CRAFTYN_MC);
                if (cardLocal != null) cardLocal.setSelected(selectedAuthType[0] == net.kdt.pojavlaunch.authenticator.AuthType.LOCAL);

                if (inputUsername != null) {
                    if (selectedAuthType[0] == net.kdt.pojavlaunch.authenticator.AuthType.LOCAL) {
                        inputUsername.setEnabled(true);
                        inputUsername.setAlpha(1.0f);
                    } else {
                        inputUsername.setEnabled(false);
                        inputUsername.setAlpha(0.4f);
                        inputUsername.setText("");
                    }
                }
                if (errorText != null) errorText.setVisibility(View.GONE);
            };

            updateAuthUI.run();

            if (cardMs != null) cardMs.setOnClickListener(v -> { selectedAuthType[0] = net.kdt.pojavlaunch.authenticator.AuthType.MICROSOFT; updateAuthUI.run(); });
            if (cardMojang != null) cardMojang.setOnClickListener(v -> { selectedAuthType[0] = net.kdt.pojavlaunch.authenticator.AuthType.CRAFTYN_MC; updateAuthUI.run(); });
            if (cardLocal != null) cardLocal.setOnClickListener(v -> { selectedAuthType[0] = net.kdt.pojavlaunch.authenticator.AuthType.LOCAL; updateAuthUI.run(); });

            if (btnSwitchAccount != null) {
                btnSwitchAccount.setOnClickListener(v -> {
                    if (selectedAccWrapper[0] != null) {
                        net.kdt.pojavlaunch.authenticator.accounts.Accounts.setCurrent(selectedAccWrapper[0]);
                        refreshAccountUI();
                        Toast.makeText(requireContext(), "Switched to " + selectedAccWrapper[0].username, Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                    } else {
                        Toast.makeText(requireContext(), "Please select an account first", Toast.LENGTH_SHORT).show();
                    }
                });
            }

            if (btnAddAccount != null) {
                btnAddAccount.setOnClickListener(v -> {
                    if (selectedAuthType[0] == net.kdt.pojavlaunch.authenticator.AuthType.MICROSOFT) {
                        dialog.dismiss();
                        Tools.swapFragment(requireActivity(), MicrosoftLoginFragment.class, MicrosoftLoginFragment.TAG, null);
                        return;
                    }
                    if (selectedAuthType[0] == net.kdt.pojavlaunch.authenticator.AuthType.CRAFTYN_MC) {
                        dialog.dismiss();
                        Tools.swapFragment(requireActivity(), CraftynLoginFragment.class, CraftynLoginFragment.TAG, null);
                        return;
                    }
                    if (inputUsername == null) return;
                    String username = inputUsername.getText().toString().trim();

                    if (android.text.TextUtils.isEmpty(username)) {
                        if (errorText != null) { errorText.setText("Username cannot be empty"); errorText.setVisibility(View.VISIBLE); }
                        return;
                    }
                    if (username.length() < 3) {
                        if (errorText != null) { errorText.setText("Username must be at least 3 characters"); errorText.setVisibility(View.VISIBLE); }
                        return;
                    }
                    if (username.length() > 16) {
                        if (errorText != null) { errorText.setText("Username must be 16 characters or less"); errorText.setVisibility(View.VISIBLE); }
                        return;
                    }
                    if (!username.matches("[a-zA-Z0-9_]+")) {
                        if (errorText != null) { errorText.setText("Only letters, numbers and _ allowed"); errorText.setVisibility(View.VISIBLE); }
                        return;
                    }

                    if (errorText != null) errorText.setVisibility(View.GONE);

                    try {
                        net.kdt.pojavlaunch.authenticator.accounts.MinecraftAccount account = net.kdt.pojavlaunch.authenticator.accounts.Accounts.create(acc -> {
                            acc.username    = username;
                            acc.authType    = net.kdt.pojavlaunch.authenticator.AuthType.LOCAL;
                            acc.accessToken = "0";
                            acc.profileId   = "00000000-0000-0000-0000-000000000000";
                            acc.refreshToken = "0";
                        });
                        net.kdt.pojavlaunch.authenticator.accounts.Accounts.setCurrent(account);
                        refreshAccountUI();
                        Toast.makeText(requireContext(), "Account '" + username + "' created!", Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                    } catch (Exception e) {
                        if (errorText != null) { errorText.setText("Failed: " + e.getMessage()); errorText.setVisibility(View.VISIBLE); }
                    }
                });
            }

            rightPane.addView(accountHubView);
        });

        // SPLIT-PANE 5: INPUT MAPPING
        navControls.setOnClickListener(v2 -> {
            v2.playSoundEffect(android.view.SoundEffectConstants.CLICK);
            net.kdt.pojavlaunch.SoundManager.playClick();
            resetNavButtons.run();
            navControls.setBackgroundResource(R.drawable.theme_button_bg);
            navControls.setTextColor(0xFFFFFFFF);

            rightPane.removeAllViews();
            Button mapBtn = new Button(requireContext());
            mapBtn.setText("OPEN CUSTOM CONTROLS MAPPING");
            mapBtn.setBackgroundResource(R.drawable.theme_button_bg);
            mapBtn.setTextColor(0xFFFFFFFF);
            mapBtn.setOnClickListener(vMap -> {
                dialog.dismiss();
                startActivity(new Intent(requireContext(), CustomControlsActivity.class));
            });
            rightPane.addView(mapBtn);
        });

        // SPLIT-PANE 6: MODPACK ENGINE (MODPACKS)
        if (navModpacks != null) {
            navModpacks.setOnClickListener(v2 -> {
                v2.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();
                resetNavButtons.run();
                navModpacks.setBackgroundResource(R.drawable.theme_button_bg);
                navModpacks.setTextColor(0xFFFFFFFF);

                rightPane.removeAllViews();
                dialog.dismiss();
                Bundle bundle = new Bundle();
                bundle.putString("mode", "modpack");
                Tools.swapFragment(requireActivity(), SearchModFragment.class, SearchModFragment.TAG, bundle);
            });
        }

        // SPLIT-PANE 7: ADDON INSTALLER (MODS, SHADERS, RESOURCE PACKS)
        if (navAddons != null) {
            navAddons.setOnClickListener(v2 -> {
                v2.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();
                resetNavButtons.run();
                navAddons.setBackgroundResource(R.drawable.theme_button_bg);
                navAddons.setTextColor(0xFFFFFFFF);

                rightPane.removeAllViews();
                dialog.dismiss();
                Bundle bundle = new Bundle();
                bundle.putString("mode", "addon");
                Tools.swapFragment(requireActivity(), SearchModFragment.class, SearchModFragment.TAG, bundle);
            });
        }


        // SPLIT-PANE 8: TELEMETRY LOGS
        navLogs.setOnClickListener(v2 -> {
            v2.playSoundEffect(android.view.SoundEffectConstants.CLICK);
            net.kdt.pojavlaunch.SoundManager.playClick();
            resetNavButtons.run();
            navLogs.setBackgroundResource(R.drawable.theme_button_bg);
            navLogs.setTextColor(0xFFFFFFFF);

            rightPane.removeAllViews();
            Button shareBtn = new Button(requireContext());
            shareBtn.setText("EXPORT SYSTEMS LOGS TELEMETRY");
            shareBtn.setBackgroundResource(R.drawable.theme_button_bg);
            shareBtn.setTextColor(0xFFFFFFFF);
            shareBtn.setOnClickListener(vShare -> {
                dialog.dismiss();
                shareLog(requireContext());
            });
            rightPane.addView(shareBtn);
        });

        // SPLIT-PANE 9: CREATORS & INFO
        if (navInfo != null) {
            navInfo.setOnClickListener(v2 -> {
                v2.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                net.kdt.pojavlaunch.SoundManager.playClick();
                resetNavButtons.run();
                navInfo.setBackgroundResource(R.drawable.theme_button_bg);
                navInfo.setTextColor(0xFFFFFFFF);

                rightPane.removeAllViews();
                View infoView = dialog.getLayoutInflater().inflate(R.layout.dialog_creators_info, rightPane, false);

                // Hide background of infoView inside FrameLayout to blend seamlessly
                infoView.setBackground(null);

                View btnTwicefear = infoView.findViewById(R.id.btn_yt_twicefear);
                View btnHellzior = infoView.findViewById(R.id.btn_yt_hellzior);

                if (btnTwicefear != null) {
                    btnTwicefear.setOnClickListener(v -> {
                        v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                        net.kdt.pojavlaunch.SoundManager.playClick();
                        Intent intent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://youtube.com/@twicefear3?si=GlmuDrjczuTf63tg"));
                        startActivity(intent);
                    });
                }

                if (btnHellzior != null) {
                    btnHellzior.setOnClickListener(v -> {
                        v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                        net.kdt.pojavlaunch.SoundManager.playClick();
                        Intent intent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://youtube.com/@hellzior01?si=wYc8fMKTlddEpPlQ"));
                        startActivity(intent);
                    });
                }

                rightPane.addView(infoView);
            });
        }

        // Default selection
        if ("account".equals(defaultTab)) {
            navAccount.performClick();
        } else {
            navSettings.performClick();
        }

        dialog.show();
    }

    private void animateItemsSequentially(ViewGroup container, boolean show) {
        int count = container.getChildCount();
        for (int i = 0; i < count; i++) {
            final View child = container.getChildAt(i);
            if (child instanceof com.kdt.mcgui.LauncherMenuButton || child instanceof TextView || child instanceof LinearLayout) {
                Animation anim = AnimationUtils.loadAnimation(requireContext(), show ? R.anim.item_fade_in : R.anim.item_fade_out);
                anim.setStartOffset(i * 50L);
                child.startAnimation(anim);
            }
        }
    }

    private void openAccountManager() {
        AccountManagerFragment sheet = new AccountManagerFragment();
        sheet.setOnAccountSelectedListener(account -> {
            Accounts.setCurrent(account);
            refreshAccountUI();
        });
        sheet.show(getChildFragmentManager(), AccountManagerFragment.TAG);
    }

    public void refreshAccountUI() {
        MinecraftAccount current = Accounts.getCurrent();
        String username = "Add Account";
        String typeLabel = "Tap to manage";

        if (current != null && current.username != null
                && !current.username.isEmpty() && !current.username.equals("0")) {
            username = current.username;
            if (current.authType != null) {
                switch (current.authType) {
                    case MICROSOFT: typeLabel = "Microsoft Account"; break;
                    case CRAFTYN_MC:typeLabel = "CraftynMC Account"; break;
                    default:        typeLabel = "Local Account";     break;
                }
            }
        }

        if (mAccountName != null) mAccountName.setText(username);
        if (mAccountTypeLabel != null) mAccountTypeLabel.setText(typeLabel);

        if (mAccountNameDisplay != null) mAccountNameDisplay.setText(username);

        if (mRootView != null) {
            refreshSkinHeadDisplay(mRootView);
            refreshSkinBodyDisplay(mRootView);
        }
    }

    /** Minimum gap between cape re-fetches, so a website change reaches the preview on resume. */
    private static final long SKIN_CAPE_REFRESH_INTERVAL_MS = 60_000L;
    private long mLastSkinCapeRefreshMs;
    /** The skin viewer dialog's preview, re-dressed when a background cape fetch lands. */
    private com.kdt.mcgui.MinecraftSkinView mViewerPreview;

    /** Cheap identity of the on-disk cape (last-modified + length), or 0 when there is none. */
    private static long capeStamp(java.io.File f) {
        return f == null ? 0L : (f.lastModified() * 31L + f.length());
    }

    /**
     * Pulls the account's cape down once, off the main thread. The model is only re-loaded
     * if the fetch actually produced a file, so a failed or capless fetch changes nothing.
     */
    private void refreshCapeInBackground(final com.kdt.mcgui.MinecraftSkinView body) {
        final long now = System.currentTimeMillis();
        if (now - mLastSkinCapeRefreshMs < SKIN_CAPE_REFRESH_INTERVAL_MS) return;
        mLastSkinCapeRefreshMs = now;
        // The cape is a garnish. Nothing in here may be allowed to disturb the skin, so a
        // failure just leaves the character without one.
        try {
            if (getContext() == null) return;

            final android.content.Context app = requireContext().getApplicationContext();
            net.kdt.pojavlaunch.authenticator.accounts.MinecraftAccount account =
                    net.kdt.pojavlaunch.authenticator.accounts.Accounts.getCurrent();
            // Every account is looked up, not just the CraftynMC ones - the backend
            // resolves by UUID and then by username, so any logged-in name can be dressed.
            if (account == null || account.username == null) return;

            final String username = account.username;
            final String profileId = account.profileId;
            // Snapshot the cape already on disk so an unchanged fetch stays a no-op and does
            // not force the viewers to reload an identical texture.
            final long beforeStamp =
                    capeStamp(net.kdt.pojavlaunch.skins.FearSkinSync.resolveCapeFile(app));
            new Thread(() -> {
                final java.io.File file = net.kdt.pojavlaunch.skins.FearSkinSync
                        .downloadCraftynCape(app, username, profileId);
                if (file == null) return;
                Tools.runOnUiThread(() -> {
                    try {
                        java.io.File resolved =
                                net.kdt.pojavlaunch.skins.FearSkinSync.resolveCapeFile(requireContext());
                        if (capeStamp(resolved) == beforeStamp) return;
                        String capePath = resolved != null ? resolved.getAbsolutePath() : null;
                        body.loadCape(capePath);
                        if (mViewerPreview != null) mViewerPreview.loadCape(capePath);
                    } catch (Throwable ignored) { }
                });
            }, "fear-cape-refresh").start();
        } catch (Throwable ignored) { }
    }

    /**
     * FEAR home: the full character, rendered from the skin the user imported,
     * standing next to the play/instance bar. It gets a slow idle turn plus a
     * gentle breathing bob so it does not look frozen.
     */
    private void refreshSkinBodyDisplay(View view) {
        com.kdt.mcgui.MinecraftSkinView body = view.findViewById(R.id.homepage_skin_body);
        if (body == null) return;

        android.content.SharedPreferences prefs =
                androidx.preference.PreferenceManager.getDefaultSharedPreferences(requireContext());
        // Ask the same resolver the resource pack uses, so the menu character and the
        // in-game player can never end up wearing two different skins.
        java.io.File resolvedSkin =
                net.kdt.pojavlaunch.skins.FearSkinSync.resolveSkinFile(requireContext());
        String activeSkinPath = resolvedSkin != null
                ? resolvedSkin.getAbsolutePath()
                : prefs.getString("active_skin_path", "steve");
        boolean activeSkinIsAlex = true; // FEAR: launcher preview always uses the slim model

        body.setShowHeadOnly(false);
        body.loadSkin(activeSkinPath, activeSkinIsAlex);
        // The cape hangs behind the character. Whatever is already on disk goes up right
        // away, and a background fetch then refreshes it for the connected account so a
        // cape picked on the website shows here without waiting for another launch.
        java.io.File cape = net.kdt.pojavlaunch.skins.FearSkinSync.resolveCapeFile(requireContext());
        body.loadCape(cape != null ? cape.getAbsolutePath() : null);
        refreshCapeInBackground(body);

        // Standing pose: no auto-spin. MinecraftSkinView handles drag itself, so
        // the player turns the character whenever they want to.
        if (mBodyRotationAnimator != null) { mBodyRotationAnimator.cancel(); mBodyRotationAnimator = null; }
        if (mBodyBobAnimator != null) { mBodyBobAnimator.cancel(); mBodyBobAnimator = null; }
        body.setRotationAngles(-20f, -5f);   // gentle three-quarter standing view
        body.setPose(mCharacterPose);
        body.setTranslationY(0f);
        // The idle gesture invalidates the 3D model every frame for ten seconds at a time.
        if (!net.kdt.pojavlaunch.prefs.LauncherPreferences.PREF_SMOOTH_LAUNCHER_UI) {
            startCharacterIdle(view);
        }
    }

    /**
     * FEAR home background: the looping clip behind the UI, plus a colour cycle
     * that follows the clip's own beat - it holds red for three seconds, then
     * blue for three, and the accent colour (PLAY button + a soft wash over the
     * screen) moves with it.
     */
    /**
     * FEAR eye button: drops the whole interface away so the clip behind it can
     * be seen clean, then brings it back. Header and home fade + shrink out, and
     * the sidebar joins in if it happens to be open.
     */
    private void bindUiToggle(View view) {
        View toggle = view.findViewById(R.id.ui_toggle_btn);
        if (toggle == null) return;

        final View header = view.findViewById(R.id.header_layout);
        final View home = view.findViewById(R.id.landscape_dashboard);
        final View tray = view.findViewById(R.id.settings_tray);
        final View scrim = view.findViewById(R.id.bg_scrim);
        final View wash = view.findViewById(R.id.color_wash);
        final boolean[] hidden = {false};

        toggle.setOnClickListener(v -> {
            v.playSoundEffect(android.view.SoundEffectConstants.CLICK);
            hidden[0] = !hidden[0];
            final boolean hide = hidden[0];
            fadeUi(header, hide);
            fadeUi(home, hide);
            if (tray != null && tray.getVisibility() == View.VISIBLE) fadeUi(tray, hide);
            // drop the scrim and the colour wash too, so the clip behind is clean
            fadeUi(scrim, hide);
            fadeUi(wash, hide);
        });
    }

    private void fadeUi(View part, boolean hide) {
        if (part == null) return;
        if (!hide) part.setVisibility(View.VISIBLE);
        part.animate()
                .alpha(hide ? 0f : 1f)
                .scaleX(hide ? 0.94f : 1f)
                .scaleY(hide ? 0.94f : 1f)
                .setDuration(320)
                .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                .withEndAction(() -> { if (hide) part.setVisibility(View.GONE); })
                .start();
    }

    /**
     * Tapping the home character used to open the skin viewer dialog. That is
     * switched off now - the model only answers to drags, so a stray tap on the
     * character no longer throws a panel over the screen.
     */
    private void bindSkinViewer(View view) {
        View body = view.findViewById(R.id.homepage_skin_body);
        if (body == null) return;
        body.setOnClickListener(null);
        body.setClickable(false);
    }

    /**
     * Character viewer: preview the skin on a big model, switch between the Steve
     * and Alex models, and cycle the three poses.
     */
    private void showSkinViewer() {
        if (getContext() == null) return;
        final View content = getLayoutInflater().inflate(R.layout.dialog_skin_viewer, null);
        final com.kdt.mcgui.MinecraftSkinView preview = content.findViewById(R.id.viewer_skin);
        if (preview == null) return;
        mViewerPreview = preview;

        final android.content.SharedPreferences prefs =
                androidx.preference.PreferenceManager.getDefaultSharedPreferences(requireContext());
        final String[] skinPath = { prefs.getString("active_skin_path", "steve") };
        final boolean[] isAlex = { true };

        preview.loadSkin(skinPath[0], isAlex[0]);
        // The viewer shows the same cape as the home character, so what you check here is
        // what the model wears.
        java.io.File viewerCape =
                net.kdt.pojavlaunch.skins.FearSkinSync.resolveCapeFile(requireContext());
        preview.loadCape(viewerCape != null ? viewerCape.getAbsolutePath() : null);
        preview.setRotationAngles(-20f, -5f);
        preview.setPose(mCharacterPose);

        final androidx.appcompat.app.AlertDialog dialog =
                new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                        .setView(content)
                        .create();

        content.findViewById(R.id.viewer_steve).setOnClickListener(b -> {
            skinPath[0] = "steve"; isAlex[0] = false;
            preview.loadSkin("steve", false);
        });
        content.findViewById(R.id.viewer_alex).setOnClickListener(b -> {
            skinPath[0] = "alex"; isAlex[0] = true;
            preview.loadSkin("alex", true);
        });
        content.findViewById(R.id.viewer_pose_standing).setOnClickListener(b ->
                { mCharacterPose = com.kdt.mcgui.MinecraftSkinView.POSE_STANDING; preview.setPose(mCharacterPose); });
        content.findViewById(R.id.viewer_pose_t).setOnClickListener(b ->
                { mCharacterPose = com.kdt.mcgui.MinecraftSkinView.POSE_T; preview.setPose(mCharacterPose); });
        content.findViewById(R.id.viewer_pose_fly).setOnClickListener(b ->
                { mCharacterPose = com.kdt.mcgui.MinecraftSkinView.POSE_FLY; preview.setPose(mCharacterPose); });

        dialog.setOnDismissListener(d -> {
            mViewerPreview = null;
            // remember the model choice and refresh the home character
            prefs.edit()
                    .putString("active_skin_path", skinPath[0])
                    .putBoolean("active_skin_is_alex", isAlex[0])
                    .apply();
            if (mRootView != null) refreshSkinBodyDisplay(mRootView);
        });
        dialog.show();
    }

    /**
     * Paint a control with the cycling accent as a light->dark gradient, so the
     * button reads as polished rather than flat. k = 0 is the red phase, k = 1
     * the blue one.
     */
    private void applyAccentGradient(View v, float k, int radiusDp) {
        if (v == null) return;
        android.animation.ArgbEvaluator eval = new android.animation.ArgbEvaluator();
        int light = (int) eval.evaluate(k, 0xFFFF6B5E, 0xFF6FA8FF);
        int dark  = (int) eval.evaluate(k, 0xFFA8121F, 0xFF1B4FA8);
        android.graphics.drawable.GradientDrawable g =
                new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{light, dark});
        g.setCornerRadius(radiusDp * getResources().getDisplayMetrics().density);
        v.setBackground(g);
    }

    /**
     * PLAY is a bare transparent button - no fill, no border. All of its weight
     * comes from a soft shadow sitting behind it, tinted with the cycling accent
     * so it still moves with the background.
     */
    /**
     * PLAY button: no colour at all - a white face at 20% opacity so the looping
     * clip shows straight through it, plus a slightly stronger white border.
     */
    private void applyPlayButton(View v, float k) {
        if (v == null || getContext() == null) return;
        final float d = getResources().getDisplayMetrics().density;
        float radius = 31f * d;

        android.graphics.drawable.GradientDrawable face = new android.graphics.drawable.GradientDrawable();
        face.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        face.setColor(0x33FFFFFF);                       // white, 20% opacity
        face.setCornerRadius(radius);
        face.setStroke(Math.max(1, (int) (1.5f * d)), 0x73FFFFFF);   // white border, ~45%

        v.setBackground(face);
        v.setElevation(0f);
    }

    // ---- character idle gesture ----
    private android.os.Handler mIdleHandler;
    private Runnable mIdleRunnable;
    private android.animation.ValueAnimator mIdleAnimator;

    /** Every 10 seconds the character glances left and right and lifts its arms. */
    private void startCharacterIdle(View view) {
        final com.kdt.mcgui.MinecraftSkinView body = view.findViewById(R.id.homepage_skin_body);
        if (body == null) return;
        if (mIdleHandler == null) mIdleHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        if (mIdleRunnable != null) mIdleHandler.removeCallbacks(mIdleRunnable);
        mIdleRunnable = new Runnable() {
            @Override
            public void run() {
                playCharacterGesture(body);
                mIdleHandler.postDelayed(this, 10000);
            }
        };
        mIdleHandler.postDelayed(mIdleRunnable, 10000);
    }

    private void playCharacterGesture(final com.kdt.mcgui.MinecraftSkinView body) {
        if (mIdleAnimator != null) mIdleAnimator.cancel();
        mIdleAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f);
        mIdleAnimator.setDuration(2600);
        mIdleAnimator.setInterpolator(new android.view.animation.LinearInterpolator());
        mIdleAnimator.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            float head = (float) Math.sin(t * Math.PI * 2.0) * 24f;   // turn left, then right
            float arm = (float) Math.abs(Math.sin(t * Math.PI * 2.0)) * 34f;  // lift, twice
            body.setAnimationAngles(head, arm);
        });
        mIdleAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                body.setAnimationAngles(0f, 0f);
            }
        });
        mIdleAnimator.start();
    }

    private void bindHomeBackground(View view) {
        // The smooth-launcher switch drops the background clip: decoding and uploading a
        // video frame behind the whole UI every frame is the single biggest cause of the
        // home screen stuttering while you scroll.
        if (net.kdt.pojavlaunch.prefs.LauncherPreferences.PREF_SMOOTH_LAUNCHER_UI) {
            View clip = view.findViewById(R.id.background_animation_view);
            if (clip != null) clip.setVisibility(View.GONE);
        }
        View bg = view.findViewById(R.id.background_animation_view);
        if (bg instanceof com.kdt.mcgui.LoopingVideoBackground) {
            ((com.kdt.mcgui.LoopingVideoBackground) bg)
                    .setVideoResource(com.fearlauncher.fear.R.raw.fear_bg_loop);
        }

        final View wash = view.findViewById(R.id.color_wash);
        final View play = view.findViewById(R.id.play_button);
        final View spinner = view.findViewById(R.id.mc_version_spinner);
        final int RED = 0xFFFF2B3A;
        final int BLUE = 0xFF2B7BE0;

        if (mColorCycleAnimator != null) mColorCycleAnimator.cancel();
        mColorCycleAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f);
        mColorCycleAnimator.setDuration(6000);
        mColorCycleAnimator.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        mColorCycleAnimator.setInterpolator(new android.view.animation.LinearInterpolator());
        final android.animation.ArgbEvaluator evaluator = new android.animation.ArgbEvaluator();
        mColorCycleAnimator.addUpdateListener(animation -> {
            float t = (float) animation.getAnimatedValue();     // 0..1 over six seconds
            float k = t < 0.5f ? t * 2f : (1f - t) * 2f;        // triangle: red -> blue -> red
            int colour = (int) evaluator.evaluate(k, RED, BLUE);
            // PLAY and the download bar follow the cycle as a gradient. The
            // instance bar stays translucent glass - no solid colour on it.
            applyPlayButton(play, k);
            if (wash != null) {
                wash.setBackgroundColor((colour & 0x00FFFFFF) | 0x26000000);
            }
        });
        // The colour cycle repaints a background and walks every button on screen several
        // times a second. It is skipped entirely when the launcher is set to run smooth.
        if (!net.kdt.pojavlaunch.prefs.LauncherPreferences.PREF_SMOOTH_LAUNCHER_UI) {
            mColorCycleAnimator.start();
        }
    }

    private void refreshSkinHeadDisplay(View view) {
        com.kdt.mcgui.MinecraftSkinView skinView = view.findViewById(R.id.homepage_skin_head);
        if (skinView == null) return;

        android.content.SharedPreferences prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(requireContext());
        java.io.File resolvedSkin =
                net.kdt.pojavlaunch.skins.FearSkinSync.resolveSkinFile(requireContext());
        String activeSkinPath = resolvedSkin != null
                ? resolvedSkin.getAbsolutePath()
                : prefs.getString("active_skin_path", "steve");
        boolean activeSkinIsAlex = true; // FEAR: launcher preview always uses the slim model

        skinView.setShowHeadOnly(true);
        skinView.loadSkin(activeSkinPath, activeSkinIsAlex);

        // Auto-rotation animation loop for 3D skin head (360 degrees continuous, looking straight)
        if (mHeadRotationAnimator != null) {
            mHeadRotationAnimator.cancel();
        }
        mHeadRotationAnimator = android.animation.ValueAnimator.ofFloat(0f, 360f);
        mHeadRotationAnimator.setDuration(6000); // 6 seconds for a full smooth 360 rotation
        mHeadRotationAnimator.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        mHeadRotationAnimator.setInterpolator(new android.view.animation.LinearInterpolator());
        mHeadRotationAnimator.addUpdateListener(animation -> {
            float val = (float) animation.getAnimatedValue();
            skinView.setRotationAngles(val, 0f);
        });
        mHeadRotationAnimator.start();

        // Setup Chat Bubble typed greetings loop
        TextView chatBubble = view.findViewById(R.id.homepage_chat_bubble);
        if (chatBubble != null) {
            if (mChatBubbleHandler == null) {
                mChatBubbleHandler = new android.os.Handler(android.os.Looper.getMainLooper());
            } else {
                if (mChatBubbleRunnable != null) {
                    mChatBubbleHandler.removeCallbacks(mChatBubbleRunnable);
                }
            }

            mChatBubbleRunnable = new java.lang.Runnable() {
                private final java.util.Random random = new java.util.Random();
                @Override
                public void run() {
                    String msg = CHAT_MESSAGES[random.nextInt(CHAT_MESSAGES.length)];
                    chatBubble.setText(msg);
                    chatBubble.setVisibility(View.VISIBLE);
                    chatBubble.setAlpha(0f);
                    chatBubble.setScaleX(0f);
                    chatBubble.setScaleY(0f);

                    // Animate scale up & fade in
                    chatBubble.animate()
                            .alpha(1f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(400)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(1.4f))
                            .withEndAction(() -> {
                                // Keep visible for 4 seconds, then fade out
                                chatBubble.postDelayed(() -> {
                                    chatBubble.animate()
                                            .alpha(0f)
                                            .scaleX(0.5f)
                                            .scaleY(0.5f)
                                            .setDuration(300)
                                            .withEndAction(() -> chatBubble.setVisibility(View.GONE))
                                            .start();
                                }, 4000);
                            })
                            .start();

                    // Re-run every 15 seconds
                    mChatBubbleHandler.postDelayed(this, 15000);
                }
            };

            // Start loop with a slight initial delay of 1 second
            mChatBubbleHandler.postDelayed(mChatBubbleRunnable, 1000);
        }
    }

    private void handlePlayButton() {
        MinecraftAccount current = Accounts.getCurrent();
        if (current == null) {
            // No account yet: open the new account screen so the player can add one.
            net.kdt.pojavlaunch.SoundManager.playClick();
            Tools.swapFragment(requireActivity(), FearAuthFragment.class, FearAuthFragment.TAG, null);
            return;
        }
        Instance instance = Instances.loadSelectedInstance();
        if (instance == null) {
            Toast.makeText(requireContext(), R.string.no_instance, Toast.LENGTH_LONG).show();
            return;
        }
        ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
    }

    private void updateVersionText() {
        Instance instance = Instances.loadSelectedInstance();
        String version = "No version selected";
        if (instance != null && instance.versionId != null && !instance.versionId.isEmpty()) {
            version = instance.versionId;
        }

        if (mVersionText != null) mVersionText.setText(version);
        if (mVersionTextDisplay != null) mVersionTextDisplay.setText(version);
    }

    private void openGameDirectory(Context context) {
        Instance instance = Instances.loadSelectedInstance();
        if (instance == null) {
            Toast.makeText(context, R.string.no_instance, Toast.LENGTH_LONG).show();
            return;
        }
        File gameDirectory = instance.getGameDirectory();
        if (FileUtils.ensureDirectorySilently(gameDirectory)) {
            openPath(context, gameDirectory, false);
        } else {
            Toast.makeText(context, R.string.gamedir_open_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void runInstallerWithConfirmation() {
        if (ProgressKeeper.getTaskCount() == 0) {
            mModInstallerLauncher.launch(null);
        } else {
            Toast.makeText(requireContext(), R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onResume() {
        // Re-read the skin so a change made in the customiser shows immediately.
        if (mRootView != null) refreshSkinBodyDisplay(mRootView);

        super.onResume();
        ExtraCore.setValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, true);
        refreshAccountUI();
        updateVersionText();
    }

    @Override
    public void onDestroyView() {

        if (mHeadRotationAnimator != null) {
            mHeadRotationAnimator.cancel();
        }
        if (mSkinRotationAnimator != null) {
            mSkinRotationAnimator.cancel();
        }
        if (mChatBubbleHandler != null && mChatBubbleRunnable != null) {
            mChatBubbleHandler.removeCallbacks(mChatBubbleRunnable);
        }
        if (mAnnouncementHandler != null && mAnnouncementRunnable != null) {
            mAnnouncementHandler.removeCallbacks(mAnnouncementRunnable);
        }
        super.onDestroyView();
        ProgressKeeper.removeTaskCountListener(mPlayStateListener);
        if (mIdleHandler != null && mIdleRunnable != null) mIdleHandler.removeCallbacks(mIdleRunnable);
        if (mIdleAnimator != null) { mIdleAnimator.cancel(); mIdleAnimator = null; }
        // The colour cycle runs forever; left alive past onDestroyView its listener
        // calls back into getResources() on a detached fragment and crashes the app.
        if (mColorCycleAnimator != null) { mColorCycleAnimator.cancel(); mColorCycleAnimator = null; }
    }
}