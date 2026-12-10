package com.zhangwenkang.cinefin.settings.domain

import android.content.SharedPreferences
import com.zhangwenkang.cinefin.language.LanguageMatcher
import com.zhangwenkang.cinefin.settings.domain.models.Preference
import com.zhangwenkang.cinefin.settings.domain.models.VideoDisplayMode
import javax.inject.Inject
import timber.log.Timber

class AppPreferences @Inject constructor(val sharedPreferences: SharedPreferences) {
    companion object {
        fun fromExistingStorage(sharedPreferences: SharedPreferences): AppPreferences =
            AppPreferences(sharedPreferences).apply { migrateLegacyLanguagePriorities() }
    }

    // Server
    val currentServer = Preference<String?>("pref_current_server", null)

    // Language
    val preferredAudioLanguage = Preference<String?>("pref_audio_language", null)
    val preferredSubtitleLanguage = Preference<String?>("pref_subtitle_language", null)

    // Language - 字幕/音轨语言优先级（逗号分隔，越靠前优先级越高）
    val preferredSubtitleLanguages = Preference("pref_subtitle_languages", "zh-Hans,zh-Hant,zh,en")
    val preferredAudioLanguages = Preference("pref_audio_languages", "zh-Hans,zh-Hant,zh,ja,en")

    /** 字幕显示模式：auto / always / off */
    val subtitleMode = Preference("pref_subtitle_mode", Constants.SubtitleMode.AUTO)

    /** 手动切换字幕/音轨后，是否把该语言记为首选（跨视频记忆） */
    val rememberTrackSelection = Preference("pref_remember_track_selection", true)

    // Interface
    /** 主题 id（CinefinThemes 注册表键）：aurora / light / amoled / dynamic / system。 */
    val theme = Preference("pref_theme", "aurora")
    /** 动态取色默认关闭：极光幕有自己的墨底 + 朱砂配色， 跟随系统壁纸会把品牌色冲掉；想要 Material You 的用户可在设置里打开。 */
    val dynamicColors = Preference("pref_dynamic_colors", false)
    val homeSuggestions = Preference<Boolean>("home_suggestions", true)
    val homeContinueWatching = Preference<Boolean>("home_continue_watching", true)
    /** W54-D（用户 2026-10-03 确认）：继续阅读 / 继续收听两条走廊的独立开关。 */
    val homeContinueReading = Preference<Boolean>("home_continue_reading", true)
    val homeContinueListening = Preference<Boolean>("home_continue_listening", true)
    val homeNextUp = Preference<Boolean>("home_next_up", true)
    /**
     * W54-D：「最近添加」按媒体类型拆成三条，各自开关。
     *
     * 逐库的「在首页显示」开关另见 [uiHomeLibrariesHidden]；旧的全局 `home_latest` 键已随本波退役。
     */
    val homeRecentlyAddedVideos = Preference<Boolean>("home_recently_added_videos", true)
    val homeRecentlyAddedBooks = Preference<Boolean>("home_recently_added_books", true)
    val homeRecentlyAddedMusic = Preference<Boolean>("home_recently_added_music", true)
    val displayExtraInfo = Preference("pref_display_extra_info", false)

    // Player
    val playerBackend = Preference("pref_player_backend", "exoplayer")
    val playerBrightness = Preference("pref_player_brightness", -1.0f)
    /** 画面比例档位。数值直接用 Media3 `PlayerView.RESIZE_MODE_*`： 0 = 适应屏幕（默认）、3 = 拉伸填满、4 = 裁剪填满。 */
    val playerResizeMode = Preference("pref_player_resize_mode", 0)

    // Player - mpv
    val playerMpv = Preference("pref_player_mpv", false)
    val playerMpvHwdec = Preference("pref_player_mpv_hwdec", "mediacodec")
    val playerMpvVo = Preference("pref_player_mpv_vo", "gpu-next")
    val playerMpvAo = Preference("pref_player_mpv_ao", "aaudio")

    // Player - gestures
    val playerGestures = Preference("pref_player_gestures", true)
    val playerGesturesVB = Preference("pref_player_gestures_vb", true)
    val playerGesturesZoom = Preference("pref_player_gestures_zoom", true)
    val playerGesturesSeek = Preference("pref_player_gestures_seek", true)
    val playerGesturesSeekTrickplay = Preference("pref_player_gestures_seek_trickplay", true)
    /** 长按左/右侧跳过章节。默认关闭，让长按保持「倍速播放」这一更常用的行为， 需要跳章节的用户可按需开启。 */
    val playerGesturesChapterSkip = Preference("pref_player_gestures_chapter_skip", false)
    val playerGesturesBrightnessRemember = Preference("pref_player_brightness_remember", false)
    val playerGesturesStartMaximized = Preference("pref_player_start_maximized", false)
    /** 当前账号是否为管理员的缓存（含账号 id）。 控制台入口依赖它——服务器短暂不可达时不该把管理员的入口也一起藏起来。 */
    val currentUserIsAdministrator = Preference("pref_current_user_is_admin", false)
    val currentUserIsAdministratorUserId = Preference("pref_current_user_is_admin_id", "")
    /** 长按倍速的档位：1.5 / 2.0 / 3.0（字符串便于配合设置项的选择控件） */
    val playerGesturesSpeedMultiplier = Preference("pref_player_gestures_speed", "2.0")
    /** 横向滑动灵敏度：low / standard / high */
    val playerGesturesSeekSensitivity =
        Preference("pref_player_gestures_seek_sensitivity", "standard")
    /** 纵向（亮度/音量）滑动灵敏度：low / standard / high */
    val playerGesturesVerticalSensitivity =
        Preference("pref_player_gestures_vertical_sensitivity", "standard")

    // Player - seeking
    val playerSeekBackInc = Preference("pref_player_seek_back_inc", 5_000L)
    val playerSeekForwardInc = Preference("pref_player_seek_forward_inc", 15_000L)
    val playerChapterMarkers = Preference("pref_player_chapter_markers", true)
    /**
     * W67 补充（负责人特批新增键）：播放器时钟格式 = `system`（跟随系统 `Settings.System.TIME_12_24`）/ `24` / `12`。
     * 供「预计结束时刻」等时钟显示共用；解析与格式化见 `PlayerClock.kt`。
     */
    val playerClockFormat = Preference("pref_player_clock_format", "system")

    // Player - Media Segments
    val playerMediaSegmentsSkipButton
        get() = Preference("pref_player_media_segments_skip_button", true)

    val playerMediaSegmentsSkipButtonType
        get() = Preference("pref_player_media_segments_skip_button_type", setOf("INTRO", "OUTRO"))

    val playerMediaSegmentsSkipButtonDuration
        get() = Preference("pref_player_media_segments_skip_button_duration", 5L)

    val playerMediaSegmentsAutoSkip
        get() = Preference("pref_player_media_segments_auto_skip", false)

    val playerMediaSegmentsAutoSkipMode
        get() =
            Preference(
                "pref_player_media_segments_auto_skip_mode",
                Constants.PlayerMediaSegmentsAutoSkip.ALWAYS,
            )

    val playerMediaSegmentsAutoSkipType
        get() = Preference("pref_player_media_segments_auto_skip_type", setOf("INTRO", "OUTRO"))

    val playerMediaSegmentsNextEpisodeThreshold
        get() = Preference("pref_player_media_segments_next_episode_threshold", 5_000L)

    // Player - trickplay
    val playerTrickplay = Preference("pref_player_trickplay", true)

    // Player - PiP
    val playerPipGesture = Preference("pref_player_picture_in_picture_gesture", false)

    /**
     * 后台继续播放：离开播放页（锁屏 / 切到别的应用）时不暂停。
     *
     * 对应官方 Android 客户端「视频播放器 → 允许后台播放音频」。D-F2（用户 2026-10-06 拍板）把默认值
     * 从「开」改为「关」（全新安装默认后台不出声）；已显式设置过的安装保留用户值——SharedPreferences 默认值只在键缺失时生效，本键没有任何初始化 / 迁移路径会写默认值。
     */
    val playerBackgroundAudio = Preference("pref_player_background_audio", false)

    // Player - 字幕（延迟 / 双语 / 外观；§1.1）
    /** 字幕延迟（毫秒）：正 = 字幕延后出现，负 = 字幕提前出现；面板按 0.1s 步长调节，范围 ±10s */
    val playerSubtitleDelayMs = Preference("pref_player_subtitle_delay_ms", 0L)

    /** 次字幕语言优先级（逗号分隔）；空串 = 关闭次字幕 */
    val secondarySubtitleLanguages = Preference("pref_secondary_subtitle_languages", "")

    /*
     * 字幕外观：主 / 次字幕各一套（2026-10-18 EXP19）。
     * 主、次不再共享一个 SubtitleStyle；旧键保留只用于一次性迁移，迁移逻辑见
     * player/local 的 SubtitleAppearancePreferences。
     */
    val playerSubtitlePrimarySizePercent =
        Preference("pref_player_subtitle_primary_size_percent", 100)
    val playerSubtitlePrimaryColor =
        Preference("pref_player_subtitle_primary_color", 0xFFFFFFFF.toInt())
    val playerSubtitlePrimaryBackgroundColor =
        Preference("pref_player_subtitle_primary_background_color", 0xFF000000.toInt())
    val playerSubtitlePrimaryBackgroundOpacity =
        Preference("pref_player_subtitle_primary_background_opacity", 0)
    val playerSubtitlePrimaryEdgeDp = Preference("pref_player_subtitle_primary_edge_dp", 2)

    val playerSubtitleSecondarySizePercent =
        Preference("pref_player_subtitle_secondary_size_percent", 90)
    val playerSubtitleSecondaryColor =
        Preference("pref_player_subtitle_secondary_color", 0xFFFFFFFF.toInt())
    val playerSubtitleSecondaryBackgroundColor =
        Preference("pref_player_subtitle_secondary_background_color", 0xFF000000.toInt())
    val playerSubtitleSecondaryBackgroundOpacity =
        Preference("pref_player_subtitle_secondary_background_opacity", 0)
    val playerSubtitleSecondaryEdgeDp = Preference("pref_player_subtitle_secondary_edge_dp", 2)

    /** 主/次字幕间距（dp，0~24） */
    val playerSubtitleGapDp = Preference("pref_player_subtitle_gap_dp", 4)

    /** 字幕块底部距画面底部的千分比（0~300；面板按 1% 步进，即 10‰） */
    val playerSubtitleBottomPermille = Preference("pref_player_subtitle_bottom_permille", 80)

    /** 新旧字幕外观键的一次性迁移标记：迁移完成后不再用旧共享键覆盖主 / 次设置 */
    val playerSubtitleAppearanceMigratedV2 =
        Preference("pref_player_subtitle_appearance_migrated_v2", false)

    /** 旧共享字幕外观键（只读迁移源，保留不删） */
    val playerSubtitleStyleSize = Preference("pref_player_subtitle_style_size", 1)

    val playerSubtitleStyleColor = Preference("pref_player_subtitle_style_color", 0)
    // 背景档位顺序：无 / 轻纱 / 半透明 / 实底 —— 默认「无」（用户 2026-10-01 反馈）
    val playerSubtitleStyleBackground = Preference("pref_player_subtitle_style_background", 0)
    val playerSubtitleStyleEdge = Preference("pref_player_subtitle_style_edge", 1)
    val playerSubtitleStylePosition = Preference("pref_player_subtitle_style_position", 1)

    // Player - 音轨（延迟；§1.2）
    /** 音轨延迟（毫秒）：正 = 声音延后，负 = 声音提前；面板按 0.05s 步长调节，范围 ±5s */
    val playerAudioDelayMs = Preference("pref_player_audio_delay_ms", 0L)

    // Player - 码率 / 解码（W12：服务器转码档位 + 硬解/软解策略；只追加，不重排既有键）
    /*
     * 播放码率档位（W86-A #42）：旧键只存整数 Mbps，只可用于一次性迁移；新键存 bps。
     * 迁移标记保证已迁移值不会再次进入旧 Mbps 换算。
     */
    private val legacyPlayerStreamingBitrate =
        Preference("pref_player_streaming_bitrate", PlayerStreamingQuality.AUTO)
    private val playerStreamingBitrateBps =
        Preference(
            "pref_player_streaming_bitrate_bps",
            PlayerStreamingQuality.AUTO,
        )
    private val playerStreamingBitrateIsBps =
        Preference("pref_player_streaming_bitrate_is_bps", false)

    /** 解码策略：hardware = 硬解优先（失败自动回退）、software = 仅软解（FFmpeg / mpv） */
    val playerDecodeMode = Preference("pref_player_decode_mode", "hardware")

    // Player - 解码回退链（W16：本地硬解 → 服务器解码/转码 → 本地软解；只追加，不重排既有键）
    /**
     * 解码回退档位：0 = 未降级；1 = 已降到服务器解码/转码；2 = 已降到本地软解。
     *
     * 由 `PlayerViewModel` 在 ExoPlayer 硬解报错时推进，落盘是为了「重启播放页续播」不丢档位； 换条目 / 用户显式改码率、内核、解码策略时清回 0。映射见
     * [PlayerDecodeFallback]。
     */
    val playerDecodeFallbackStage = Preference("pref_player_decode_fallback_stage", 0)

    /** 触发解码回退的媒体 id（空 = 无）；条目变化时自动清空回退档位，避免影响下一部片 */
    val playerDecodeFallbackMediaId = Preference("pref_player_decode_fallback_media_id", "")

    // Player - 解码回退会话 / 循环保护 / 开关（W19：只追加，不重排既有键）
    /**
     * 回退档位所属的播放会话 id（空 = 无）。
     *
     * 回退重启（Activity recreate）会带着同一个会话 id，档位在会话内保持；新开播放页 / 通知另起播放会用新的会话 id，判定为「换会话」并把档位清零。旧实现按
     * Intent 条目 id 比对，季 / 剧集入口与队列换集时 Intent 条目 ≠ 实际播放条目，每次回退重启都会清零档位 → 死循环（W19 真机实测 7 次重启 / 分钟）。
     */
    val playerDecodeFallbackSession = Preference("pref_player_decode_fallback_session", "")

    /**
     * 回退重启守卫（循环保护）：`mediaId|targetStage|attempts`，同一媒体 + 同一目标档位的重启次数。 只在「新播放会话」或用户显式改配置时清零，见
     * [PlayerDecodeFallback]。
     */
    val playerDecodeFallbackGuard = Preference("pref_player_decode_fallback_guard", "")

    /** 允许当前条目在明确的解码故障后尝试一次备用内核（默认开启）。 */
    val playerAutoFallback = Preference("pref_player_auto_fallback", true)

    // Downloads
    val downloadOverMobileData = Preference("pref_downloads_mobile_data", false)
    val downloadWhenRoaming = Preference("pref_downloads_roaming", false)
    /** W50 自研下载引擎：同时下载数（1–3，默认 2）。设置 UI 由 W51 补。 */
    val downloadConcurrency = Preference("pref_download_concurrency", 2)

    /** W57：下载限速（MB/s，0 = 不限速；每次任务启动时读取）。 */
    val downloadSpeedLimitMbps = Preference("pref_download_speed_limit_mbps", 0)
    /** W50 自研下载引擎：下载完成通知开关（默认开）；关闭后仍保留进行中前台服务通知。 */
    val downloadCompleteNotification = Preference("pref_download_complete_notification", true)

    // Updates（W89-A：只持久化自动检查的小状态，不存下载 offset / 任务输入）
    /** 最后一次自动检查尝试时间。网络或确定性解析失败也会先写入，用于保证自动检查最多每 24 小时一次。 0 = 从未尝试；手动检查不写此键。 */
    val updateAutomaticCheckAttemptAt = Preference("pref_update_auto_check_attempt_at", 0L)

    /** 最后一次成功完成发现（含“已是最新”）的时间；0 = 从未成功。 */
    val updateLastSuccessfulCheckAt = Preference("pref_update_last_success_at", 0L)

    // Network
    val requestTimeout =
        Preference("pref_network_request_timeout", Constants.NETWORK_DEFAULT_REQUEST_TIMEOUT)
    val connectTimeout =
        Preference("pref_network_connect_timeout", Constants.NETWORK_DEFAULT_CONNECT_TIMEOUT)
    val socketTimeout =
        Preference("pref_network_socket_timeout", Constants.NETWORK_DEFAULT_SOCKET_TIMEOUT)

    // Cache
    val imageCache = Preference("pref_image_cache", true)
    /** 图片磁盘缓存上限（MB）。默认 [ImageCacheSize.DEFAULT_MB] = 不设上限； 存量用户已存的数值（如旧的 50）原样生效，不做迁移。 */
    val imageCacheSize = Preference("pref_image_cache_size", ImageCacheSize.DEFAULT_MB)

    // Sorting
    val sortBy = Preference("pref_sort_by", "SortName")
    val sortOrder = Preference("pref_sort_order", "Ascending")

    // Offline mode
    val offlineMode = Preference("pref_offline_mode", false)
    /** 目录作用域提交通知；实际 server / user / mode 仍从各自真源读取。 */
    val mediaCatalogScopeRevision = Preference("pref_media_catalog_scope_revision", 0L)
    /**
     * W36：被关闭「允许离线模式观看」的书籍 id（书籍离线文件不经过 `sources` 表， 开关状态只能落在偏好里；视频 / 音乐用 `sources.allowOffline`）。
     */
    val offlineBlockedBooks = Preference("pref_offline_blocked_books", emptySet<String>())
    /**
     * W36 预留（W37 实现内容）：离线媒体库里是否显示「本地媒体库」入口。
     *
     * W36 只落地开关位与持久化；「建立本地媒体库」（SAF 添加文件夹）属于 W37。
     */
    val localLibraryVisible = Preference("pref_local_library_visible", false)

    // Reader
    /** 阅读模式：scroll / paged / two_column。 */
    val readerMode = Preference("pref_reader_mode", "scroll")

    /** 正文字号倍数（Readium fontSize，1.0 = 100%）。 */
    val readerFontSize = Preference("pref_reader_font_size", 1.0f)

    /** 行距倍数。 */
    val readerLineHeight = Preference("pref_reader_line_height", 1.2f)

    /** 页面边距倍数。 */
    val readerPageMargins = Preference("pref_reader_page_margins", 1.0f)

    /** 内置字体：publisher / serif / sans / monospace。 */
    val readerFontFamily = Preference("pref_reader_font_family", "publisher")

    /** 阅读主题：paper / eyecare / dark / oled / system。 */
    val readerTheme = Preference("pref_reader_theme", "dark")

    /** 正文对齐：justify / start / center。 */
    val readerTextAlign = Preference("pref_reader_text_align", "justify")

    /** 漫画右起翻页（RTL）：只影响 PDF / CBZ 的分页 / 双栏方向；滚动模式保持纵向顺序。 */
    val readerRtl = Preference("pref_reader_rtl", false)

    /** 正文字重（W6-T5）：400 / 500 / 700，提交前换算为 Readium `fontWeight` 倍数。 */
    val readerFontWeight = Preference("pref_reader_font_weight", 400)

    /** 段间距（W6-T5）：0–2em，映射 Readium `paragraphSpacing`（rem）。 */
    val readerParagraphSpacing = Preference("pref_reader_paragraph_spacing", 0f)

    /** 首行缩进（W6-T5）：开 = 2em，映射 Readium `paragraphIndent`。 */
    val readerParagraphIndent = Preference("pref_reader_paragraph_indent", false)

    /** 连字符（W6-T5）：映射 Readium `hyphens`；默认关。 */
    val readerHyphens = Preference("pref_reader_hyphens", false)

    /** 纸色主题自定义色（W6-T5）：JSON，见 [ReaderThemeCustomJson]；空串 = 默认。 */
    val readerThemeCustomPaper = Preference(ReaderThemeCustomJson.prefName("paper"), "")

    /** 护眼主题自定义色（W6-T5）。 */
    val readerThemeCustomEyeCare = Preference(ReaderThemeCustomJson.prefName("eyecare"), "")

    /** 深色主题自定义色（W6-T5）；「跟随」在系统深色时沿用这条。 */
    val readerThemeCustomDark = Preference(ReaderThemeCustomJson.prefName("dark"), "")

    /** OLED 主题自定义色（W6-T5）。 */
    val readerThemeCustomOled = Preference(ReaderThemeCustomJson.prefName("oled"), "")

    /**
     * TXT 分章正则（W6-T7）：TXT 导入时按它切章；空串 / 非法正则回落 [TxtChapterRules.DEFAULT_CHAPTER_REGEX]。
     *
     * 本次只落模型与默认值，设置面板入口后续补（任务卡 T7 口径）。
     */
    val readerTxtChapterRegex =
        Preference("pref_reader_txt_chapter_regex", TxtChapterRules.DEFAULT_CHAPTER_REGEX)

    /**
     * 书架「移出」的服务器条目（W6-T10，READER-39）：**纯本地隐藏标记**，不写 / 不删服务器数据（红线）。
     *
     * 值 = Jellyfin itemId 字符串集合；「加入书架」= 从集合移除。
     */
    val readerShelfHiddenIds = Preference<Set<String>>("pref_reader_shelf_hidden", emptySet())

    /**
     * 本地书架登记（W6-T10，READER-39）：SAF 导入的单文件书籍（`uri` + `name` + 加入时间 JSON 数组）。
     *
     * 只存索引，**不拷贝源文件**；读取失败回落空列表。格式见 `LocalShelfRegistry`。
     */
    val readerLocalShelf = Preference("pref_reader_local_shelf", "")

    // Migrations
    val mpvMigrated = Preference("mpv_migrated", false)

    // Interface - 导航信息架构（W6-R6N，2026-10-01；只追加 pref_ui_* 前缀，不重排既有键）
    /** 音乐模式「使用哪个音乐库」：null = 自动（服务器上全部音乐库）。 */
    val uiMusicLibraryId = Preference<String?>("pref_ui_music_library_id", null)

    /** 书架「使用哪个书籍库」：null = 自动（第一个非空书籍库）。 */
    val uiBookshelfLibraryId = Preference<String?>("pref_ui_bookshelf_library_id", null)

    /**
     * 视频模式页「显示哪个库」（W54-C，用户 2026-10-03 确认）：null = 全部视频库（`movies` + `tvshows`）。
     *
     * 视频页顶栏「库选择」写入这里：库卡模式 = 过滤显示哪些库卡；聚合模式 = 只聚合该库条目。 服务器上该库被删除 / 不再属于 movies·tvshows
     * 时回落「全部库」（不偷偷改选别家）。
     */
    val uiVideoLibraryId = Preference<String?>("pref_ui_video_library_id", null)

    /** 侧栏（平板侧轨 / 抽屉）条目可见性。客户端设置始终可见，保证入口不会把自己关掉。 */
    val uiSidebarShowHome = Preference("pref_ui_sidebar_show_home", true)

    /**
     * W53（用户 2026-10-03 确认）：侧栏「视频」入口开关，与首页 / 音乐 / 书架 / 媒体库 / 下载并列。
     *
     * 只作用于侧栏（平板侧轨 / 手机抽屉）；手机底栏的四个 Tab 不受这些开关影响（既有语义）。
     */
    val uiSidebarShowVideo = Preference("pref_ui_sidebar_show_video", true)
    val uiSidebarShowMedia = Preference("pref_ui_sidebar_show_media", true)
    val uiSidebarShowMusic = Preference("pref_ui_sidebar_show_music", true)
    val uiSidebarShowBookshelf = Preference("pref_ui_sidebar_show_bookshelf", true)
    val uiSidebarShowDownloads = Preference("pref_ui_sidebar_show_downloads", true)
    val uiSidebarShowConsole = Preference("pref_ui_sidebar_show_console", true)
    val uiSidebarShowMetadata = Preference("pref_ui_sidebar_show_metadata", true)

    /**
     * 「隐藏底栏」（W42 新增，用户 2026-10-03 确认）：紧凑形态隐藏底部导航栏；重启保留。
     *
     * 平板形态没有底栏（侧轨常驻），设置页会把该开关置灰并给出一行说明。默认关。
     */
    val hideBottomBar = Preference("pref_hide_bottom_bar", false)

    /**
     * 服务器媒体库目录缓存（[com.zhangwenkang.cinefin.settings.domain.models.LibraryCatalog] 编码）。
     *
     * 设置模块不能依赖 data 层（data/settings 依赖方向相反），所以由 `DrawerViewModel` 在加载抽屉数据时写入， 设置页再读出来渲染「首页 / 音乐 /
     * 书架使用哪个媒体库」的动态选项。
     */
    val uiLibraryCatalog = Preference("pref_ui_library_catalog", "")

    /**
     * W54-D 首页模块的库级偏好（用户 2026-10-03 确认「全部按推荐」）。旧的 「首页媒体库」单选 `pref_ui_home_library_id`
     * 已删除——它只让首页显示一个库的最新内容， 正是「首页只有最新电影」的根因；迁移说明见 `docs/UI_PLAN.md` D60。
     *
     * - [uiHomeLibrariesHidden]：关掉「在首页显示」的库 id 集合，默认空 = 全部开；
     * - [uiHomeLibraryPages]：库 id → 默认分页 key 映射（先落盘，库页 tabs 消费）；
     * - [uiHomeLibraryOrder]：用户调整过的媒体库顺序（未列出的库按服务器顺序追加）。
     */
    val uiHomeLibrariesHidden = Preference("pref_ui_home_libraries_hidden", emptySet<String>())

    val uiHomeLibraryPages = Preference("pref_ui_home_library_pages", "")

    val uiHomeLibraryOrder = Preference("pref_ui_home_library_order", "")

    /**
     * 视频模式页显示方式（W53，用户 2026-10-03 确认）：`cards` = 库卡列表（默认）/ `aggregated` = 聚合列表。
     *
     * 取值见 [com.zhangwenkang.cinefin.settings.domain.models.VideoDisplayMode]；设置页「媒体库」子页可选。
     */
    val uiVideoDisplayMode =
        Preference(
            "pref_ui_video_display_mode",
            VideoDisplayMode.defaultValue.value,
        )

    // Music（W21-R2；只追加 pref_music_* 前缀，不重排既有键）
    /** 应用重启后恢复上次音乐队列与播放位置（MU-3 队列保存）。默认开。 */
    val musicResumeQueue = Preference("pref_music_resume_queue", true)

    /** 音乐页最近停留的分类；冷启动和重新进入时直接恢复，未知旧值回落「建议」。 */
    val musicLastTab = Preference("pref_music_last_tab", "SUGGESTIONS")

    // Music（W5-T12 Auto DJ；继续只追加 pref_music_* 前缀，不重排既有键）
    /** 队列自然播完后自动续播相似曲目（Auto DJ，MUSIC-14）；默认关。 */
    val musicAutoDj = Preference("pref_music_auto_dj", false)

    // Music（W23-MUSIC 桌面歌词；继续只追加 pref_music_* 前缀，不重排既有键）
    /** 桌面歌词悬浮窗开关（需要「显示在其他应用上层」权限，无权限时悬浮窗不显示）。 */
    val musicLyricsOverlay = Preference("pref_music_lyrics_overlay", false)

    /** 桌面歌词文字颜色档位（[com.zhangwenkang.cinefin.music.data.LyricsOverlayTint] 的 key）。 */
    val musicLyricsOverlayTint = Preference("pref_music_lyrics_overlay_tint", "moon_white")

    /** 桌面歌词字号档位（[com.zhangwenkang.cinefin.music.data.LyricsOverlaySize] 的 key）。 */
    val musicLyricsOverlaySize = Preference("pref_music_lyrics_overlay_size", "medium")

    /** 桌面歌词显示语言（`LyricsDisplayLanguage.name`；文档里没有该语言时回落默认）。 */
    val musicLyricsOverlayLanguage =
        Preference("pref_music_lyrics_overlay_language", "SIMPLIFIED_CHINESE")

    /** 桌面歌词锁定：锁定后不可拖动（仍可单击打开设置面板）。 */
    val musicLyricsOverlayLocked = Preference("pref_music_lyrics_overlay_locked", false)

    // Music（W24-MUSIC 桌面歌词位置持久化；继续只追加 pref_music_* 前缀，不重排既有键）
    /** 桌面歌词悬浮窗左上角 X（像素；-1 = 尚未记录，使用默认位）。 */
    val musicLyricsOverlayX = Preference("pref_music_lyrics_overlay_x", -1)

    /** 桌面歌词悬浮窗左上角 Y（像素；-1 = 尚未记录，使用默认位）。 */
    val musicLyricsOverlayY = Preference("pref_music_lyrics_overlay_y", -1)

    // Music（W25-MUSIC 悬浮窗保持显示时长档位；继续只追加 pref_music_* 前缀，不重排既有键）
    /** 桌面歌词无操作自动隐藏的保持时长档位（`LyricsOverlayIdle` 的 key；`3s` 为默认，`always` = 常显）。 */
    val musicLyricsOverlayIdle = Preference("pref_music_lyrics_overlay_idle", "3s")

    // Music（歌词页 / 面板字号、行距、对齐与双语默认值；继续只追加 pref_music_* 前缀，不重排既有键）
    /** 歌词页 / 歌词面板字号档位（`LyricsFontScale` 的 key；`standard` = 既有观感·默认）。 */
    val musicLyricsFontScale = Preference("pref_music_lyrics_font_scale", "standard")

    /** 歌词页 / 歌词面板行距档位（`LyricsLineSpacing` 的 key；`standard` = 既有行高·默认）。 */
    val musicLyricsLineSpacing = Preference("pref_music_lyrics_line_spacing", "standard")

    /** 空值随页面默认，用户选择后保存 `start` 或 `center`。 */
    val musicLyricsAlignment = Preference("pref_music_lyrics_alignment", "")

    /**
     * 歌词双语对照（W79-MUSIC · #35，**三态**）：`""` = 从未显式设置 → 生效值默认**开**； `on` / `off` =
     * 用户显式选择（手动关过的一直保持关）。解析见 `LyricsBilingualPreference`。
     */
    val musicLyricsBilingual = Preference("pref_music_lyrics_bilingual", "")

    // Music（W30-MUSIC-FX 音乐音效 EQ / ReplayGain / 交叉淡化；继续只追加 pref_music_* 前缀，不重排既有键）
    /** 均衡器开关（W30-MUSIC-FX）。默认关，保持既有听感不变。 */
    val musicEqualizerEnabled = Preference("pref_music_eq_enabled", false)

    /** 均衡器预设 key（`MusicEqualizerPreset.key`；`custom` = 使用 [musicEqualizerCustomBands]）。 */
    val musicEqualizerPreset = Preference("pref_music_eq_preset", "flat")

    /**
     * 自定义频段增益（逗号分隔 dB，十段：31.25 Hz–16 kHz；W5-T6 起十段口径）。
     *
     * 旧版本的 5 段值在音效中枢初始化时一次性插值迁移（读旧写新），不在这里做运行时解释。
     */
    val musicEqualizerCustomBands =
        Preference(
            "pref_music_eq_custom_bands",
            "0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0",
        )

    /** ReplayGain 模式 key（`off` / `track` / `album`；对齐 mpv 的 `replaygain` 三态）。默认关。 */
    val musicReplayGainMode = Preference("pref_music_replaygain_mode", "off")

    /** 交叉淡化档位（秒；0 = 关闭，可选 2 / 4 / 6）。默认关。 */
    val musicCrossfadeSeconds = Preference("pref_music_crossfade_seconds", 0)

    /**
     * 音乐音质档位（MUSIC-03 / V2-D116）：0 = 自动、-1 = 原始禁转码、具体 bps = 320/256/192/128 kbps 档。
     *
     * 档位解析统一走 [MusicStreamingQuality]，`data` 层与播放决策不得各自解释原值。
     */
    val musicStreamingQuality =
        Preference("pref_music_streaming_quality", MusicStreamingQuality.AUTO)

    // Local library（W37 本地媒体库；只追加 pref_local_* / pref_music_* 前缀，不重排既有键）
    /** 音乐曲库来源筛选：`ALL` / `SERVER` / `LOCAL`。 */
    val localLibraryMusicSource = Preference("pref_music_source_filter", "ALL")

    /** 音乐列表是否显示「本地 / 服务器」来源徽标。 */
    val localLibrarySourceBadge = Preference("pref_music_source_badge", true)

    /**
     * W3-T14：歌曲 Tab 客户端排序与分页（全部是客户端行为，不改服务端请求参数）。
     *
     * 排序键 = `NAME` / `ALBUM` / `ARTIST` / `DATE_ADDED` / `DATE_PLAYED` / `DURATION`；未知值由调用方回落
     * `NAME`。 每页数量可选 50 / 100 / 200（默认 100），只作用于歌曲 Tab 的分页栏。
     */
    val musicSongSortKey = Preference("pref_music_song_sort_key", "NAME")

    val musicSongSortAscending = Preference("pref_music_song_sort_ascending", true)

    val musicSongPageSize = Preference("pref_music_song_page_size", 100)

    /** 本地库条目在「继续观看 / 最近播放」是否显示视频首帧封面（本地生成，默认开）。 */
    val localLibraryVideoCover = Preference("pref_local_library_video_cover", true)

    /**
     * 读取播放码率偏好。
     *
     * 首次升级时从旧整数 Mbps 键迁移到新 bps 键，并在同一次 SharedPreferences 写入中落迁移标记；此后只读新键。
     */
    fun getPlayerStreamingBitrate(): Long {
        val migrated = getValue(playerStreamingBitrateIsBps)
        val value =
            PlayerStreamingQuality.resolveStoredPreference(
                legacyValue = getValue(legacyPlayerStreamingBitrate),
                bitsPerSecondValue = getValue(playerStreamingBitrateBps),
                migratedToBitsPerSecond = migrated,
            )
        if (!migrated) {
            sharedPreferences
                .edit()
                .putLong(playerStreamingBitrateBps.backendName, value)
                .putBoolean(playerStreamingBitrateIsBps.backendName, true)
                .apply()
        }
        return value
    }

    /** 写入新 bps 语义；显式选档同时完成迁移，避免新值以后被旧 Mbps 规则二次换算。 */
    fun setPlayerStreamingBitrate(value: Long) {
        require(
            value == PlayerStreamingQuality.AUTO ||
                value == PlayerStreamingQuality.ORIGINAL ||
                PlayerStreamingQuality.qualityPresets().any { it.bitsPerSecond == value }
        ) {
            "Unsupported player streaming bitrate: $value"
        }
        sharedPreferences
            .edit()
            .putLong(playerStreamingBitrateBps.backendName, value)
            .putBoolean(playerStreamingBitrateIsBps.backendName, true)
            .apply()
    }

    fun lastAutomaticUpdateCheckAttemptAt(): Long = getValue(updateAutomaticCheckAttemptAt)

    fun lastSuccessfulUpdateCheckAt(): Long = getValue(updateLastSuccessfulCheckAt)

    @Synchronized
    fun markMediaCatalogScopeChanged() {
        setValue(mediaCatalogScopeRevision, getValue(mediaCatalogScopeRevision) + 1L)
    }

    /** 自动检查门控必须先于网络写入磁盘；返回 false 时调用方不得发网络请求。 使用 commit 而不是 apply，避免“已发网络但门控尚未落盘”的跨进程窗口。 */
    fun recordAutomaticUpdateCheckAttempt(epochMs: Long): Boolean =
        sharedPreferences
            .edit()
            .putLong(updateAutomaticCheckAttemptAt.backendName, epochMs)
            .commit()

    fun recordSuccessfulUpdateCheck(epochMs: Long): Boolean =
        sharedPreferences.edit().putLong(updateLastSuccessfulCheckAt.backendName, epochMs).commit()

    private fun migrateLegacyLanguagePriorities() {
        val migration = "pref_language_priority_codes_migrated"
        if (sharedPreferences.getBoolean(migration, false)) return

        val audio = getValue(preferredAudioLanguage)
        val subtitle = getValue(preferredSubtitleLanguage)
        if (audio == null && subtitle == null) return

        val editor = sharedPreferences.edit()
        fun repair(raw: String?, preference: Preference<String>, defaults: List<String>) {
            val tag = LanguageMatcher.normalize(raw) ?: return
            val current = getValue(preference)
            val oldWrongTag =
                when (raw?.trim()?.lowercase()) {
                    "ben",
                    "ven" -> LanguageMatcher.ENGLISH
                    "jav" -> LanguageMatcher.JAPANESE
                    "kom",
                    "kon" -> LanguageMatcher.KOREAN
                    "zha" -> LanguageMatcher.CHINESE
                    else -> null
                }
            val oldPriority =
                LanguageMatcher.priorityToString(
                    LanguageMatcher.buildPriority(oldWrongTag, defaults)
                )
            // A different persisted list can come from a later manual track change or preset.
            if (current == oldPriority || !sharedPreferences.contains(preference.backendName)) {
                val corrected =
                    LanguageMatcher.priorityToString(LanguageMatcher.buildPriority(tag, defaults))
                editor.putString(preference.backendName, corrected)
            }
        }

        repair(audio, preferredAudioLanguages, LanguageMatcher.DEFAULT_AUDIO_PRIORITY)
        repair(subtitle, preferredSubtitleLanguages, LanguageMatcher.DEFAULT_SUBTITLE_PRIORITY)
        editor.putBoolean(migration, true).apply()
    }

    inline fun <reified T> getValue(preference: Preference<T>): T {
        return try {
            @Suppress("UNCHECKED_CAST")
            when (preference.defaultValue) {
                is Boolean ->
                    sharedPreferences.getBoolean(preference.backendName, preference.defaultValue)
                        as T
                is Int ->
                    sharedPreferences.getInt(preference.backendName, preference.defaultValue) as T
                is Long ->
                    sharedPreferences.getLong(preference.backendName, preference.defaultValue) as T
                is Float ->
                    sharedPreferences.getFloat(preference.backendName, preference.defaultValue) as T
                is String? ->
                    sharedPreferences.getString(preference.backendName, preference.defaultValue)
                        as T
                is Set<*> ->
                    sharedPreferences.getStringSet(
                        preference.backendName,
                        preference.defaultValue as Set<String>,
                    ) as T
                else -> preference.defaultValue
            }
        } catch (_: Exception) {
            Timber.w(
                "Failed to load ${preference.backendName} preference. Resetting to default value..."
            )
            setValue(preference, preference.defaultValue)
            preference.defaultValue
        }
    }

    inline fun <reified T> setValue(preference: Preference<T>, value: T) {
        val editor = sharedPreferences.edit()
        @Suppress("UNCHECKED_CAST")
        when (preference.defaultValue) {
            is Boolean -> editor.putBoolean(preference.backendName, value as Boolean)
            is Int -> editor.putInt(preference.backendName, value as Int)
            is Long -> editor.putLong(preference.backendName, value as Long)
            is Float -> editor.putFloat(preference.backendName, value as Float)
            is String? -> editor.putString(preference.backendName, value as String?)
            is Set<*> -> editor.putStringSet(preference.backendName, value as Set<String>)
            else -> throw Exception()
        }
        editor.apply()
    }
}

interface OfflineModeWritePort {
    suspend fun setOfflineMode(enabled: Boolean)
}
