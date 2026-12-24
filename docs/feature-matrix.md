# Feature Matrix

Every row corresponds 1-to-1 with an entry in `FeatureCatalog.kt` (`55` total features across 5 categories).

| FeatureCatalog ID | Category | Default | Sub-options | Target Restart | Capability Flag |
|---|---|---|---|---|---|
| `interface.ios_theme` | Interface | `true` | Preset preview selector (`ios_18_clean`, `ios_17_classic`, `ios_compact`); **pilot/partial**: system-bar chrome + injected iOS bottom tab bar on Home (stock-nav tap forwarding) + one-shot view-hierarchy dump log; header/bubbles/layout not yet injected | Yes | `cap_ios_theme` |
| `interface.status_view_blur` | Interface | `false` | Intensity slider (`0..100`) + Disable button | No | `cap_status_blur` |
| `interface.conversation_preview` | Interface | `false` | None | No | `cap_conv_preview` |
| `interface.edited_message_styling` | Interface | `false` | Style variant (`subtle`, `pill`, `italic_badge`) | No | `cap_edited_style` |
| `interface.theme_customization` | Interface | `false` | Theme preset browser + local JSON/ZIP import + active indicator | Yes | `cap_theme_store` |
| `interface.dark_light_switch` | Interface | `true` | Mirrors controller theme independently of system | No | `cap_dark_switch` |
| `interface.custom_font` | Interface | `false` | Font preset preview + reset to default | Yes | `cap_custom_font` |
| `interface.custom_bubble` | Interface | `false` | Bubble preset preview + reset to default | Yes | `cap_custom_bubble` |
| `interface.custom_header` | Interface | `false` | Header preset preview + reset to default | Yes | `cap_custom_header` |
| `interface.custom_app_icon` | Interface | `false` | App icon preset preview + reset to default | Yes | `cap_app_icon` |
| `interface.home_layout` | Interface | `false` | `bottom_tabs`, `floating_bar`, `compact_rows` | Yes | `cap_home_layout` |
| `interface.chat_room_layout` | Interface | `false` | `ios_compact`, `ios_spacious`, `bubble_centered` | Yes | `cap_chat_layout` |
| `interface.per_contact_notification` | Interface | `false` | Contact/JID editor + profile list | No | `cap_contact_notif` |
| `interface.sticker_manager` | Interface | `false` | Pack list + import + per-pack toggle | No | `cap_sticker_mgr` |
| `interface.profile_picture_source` | Interface | `false` (`default`) | `default`, `emoji`, `sticker`, `web` + mode input | No | `cap_avatar_source` |
| `interface.language` | Interface | `false` (`system`) | `system`, `in`, `en`, `es`, `hi`, `ar` (RTL) | No | `cap_locale` |
| `privacy.hide_online` | Privacy | `false` | Hooks `X.13u.A00` (`setAvailable`) on WA 2.27.1.71 | No | `cap_hide_online` |
| `privacy.last_seen_freeze` | Privacy | `false` | Contact allowlist editor; shares `X.13u.A00` hook | No | `cap_freeze_last_seen` |
| `privacy.per_contact_online_override` | Privacy | `false` | Per-contact override list | No | `cap_contact_presence_override` |
| `privacy.hide_blue_tick_contacts` | Privacy | `false` | Apply-to (`all`, `except_selected`, `only_selected`) | No | `cap_blue_tick` |
| `privacy.hide_blue_tick_groups` | Privacy | `false` | Apply-to (`all`, `except_selected`, `only_selected`) | No | `cap_blue_tick` |
| `privacy.hide_blue_tick_broadcasts` | Privacy | `false` | Apply-to (`all`, `except_selected`, `only_selected`) | No | `cap_blue_tick` |
| `privacy.hide_second_tick_contacts` | Privacy | `false` | Apply-to (`all`, `except_selected`, `only_selected`); hooks `X.12s.A0e` on WA 2.27.1.71 | No | `cap_second_tick` |
| `privacy.hide_second_tick_groups` | Privacy | `false` | Apply-to (`all`, `except_selected`, `only_selected`); hooks `X.12s.A0e` on WA 2.27.1.71 | No | `cap_second_tick` |
| `privacy.hide_second_tick_broadcasts` | Privacy | `false` | Apply-to (`all`, `except_selected`, `only_selected`); hooks `X.12s.A0e`/`A0f` on WA 2.27.1.71 | No | `cap_second_tick` |
| `privacy.show_blue_tick_after_reply` | Privacy | `false` | None | No | `cap_blue_after_reply` |
| `privacy.hide_typing_trigger` | Privacy | `false` | Hooks `X.Cj9.A01` (`sendComposing`) on WA 2.27.1.71 | No | `cap_hide_typing` |
| `privacy.anti_delete_messages` | Privacy | `false` | Hooks `X.1CK.A02` (`X.1xg`, incoming only) on WA 2.27.1.71 | No | `cap_anti_revoke` |
| `privacy.hide_view_status` | Privacy | `false` | Hooks `Job.A0Z` (`receiptClass="status"` / `status@broadcast` / newsletter view) | No | `cap_hide_status_view` |
| `privacy.anti_delete_status` | Privacy | `false` | Hooks `X.1CK.A02` (`status@broadcast`, incoming only) on WA 2.27.1.71 | No | `cap_anti_delete_status` |
| `privacy.status_saver` | Privacy | `false` | None | No | `cap_status_saver` |
| `privacy.disable_forward_tag` | Privacy | `false` | None | No | `cap_disable_forward_tag` |
| `privacy.who_can_call_me` | Privacy | `false` (`everyone`) | `everyone`, `contacts`, `nobody`, `selected` + overrides | No | `cap_call_privacy` |
| `privacy.aeroplane_mode` | Privacy | `false` | None | No | `cap_aeroplane_mode` |
| `privacy.hide_chat` | Privacy | `false` | Lock type (`pin`/`pattern`/`biometric`), enrollment, unlock test, no status-bar notif | No | `cap_hide_chat` |
| `privacy.app_lock` | Privacy | `false` | Lock type, enrollment, recovery Q/A, unlock test, Photo Picker wallpaper | Yes | `cap_app_lock` |
| `privacy.hide_media_from_gallery` | Privacy | `false` | Per-type toggles (images, videos, GIFs, audio, documents) | No | `cap_hide_media` |
| `messaging.unsaved_number` | Messaging | `true` | Phone number input + launcher shortcut | No | `cap_unsaved_msg` |
| `messaging.message_to_self` | Messaging | `true` | Direct compose launcher shortcut | No | `cap_msg_self` |
| `messaging.delete_after_send` | Messaging | `false` | Delay selector (`10`, `30`, `60`, `300`, `3600` s) | No | `cap_delete_after_send` |
| `messaging.scheduler` | Messaging | `false` | Recipient/ISO editor + queue list + cancel | No | `cap_scheduler` |
| `messaging.auto_reply_contacts` | Messaging | `false` | Trigger rule + keyword + template flag | No | `cap_auto_reply` |
| `messaging.auto_reply_groups` | Messaging | `false` | Trigger rule + keyword + template flag | No | `cap_auto_reply` |
| `messaging.auto_reply_unknown` | Messaging | `false` | Trigger rule + keyword + template flag | No | `cap_auto_reply` |
| `messaging.advanced_media_send` | Messaging | `false` | Lossless toggle, max video (`10..50` MB), max images (`10..90`) | No | `cap_media_limits` |
| `messaging.status_enhancement` | Messaging | `false` | Limits display (`250` chars, `7` min) | No | `cap_status_enhance` |
| `account.dual_whatsapp` | Account & Safety | `false` | Secondary account pairing toggle & status | Yes | `cap_dual_account` |
| `account.anti_ban` | Account & Safety | `true` | Current protection posture indicator | Yes | `cap_anti_ban` |
| `account.who_blocked_me` | Account & Safety | `false` | Trigger button + pending/results display | No | `cap_blocked_check` |
| `account.unlimited_chats` | Account & Safety | `false` | None | Yes | `cap_unlimited_chats` |
| `module.master_switch` | Module | `false` | Prominent top card on Home + Onboarding step 4 | No | `cap_core` |
| `module.auto_apply_on_boot` | Module | `true` | Gated by `RootBridge` LSPosed check | No | `cap_core` |
| `module.prefer_hot_reload` | Module | `true` | Respects module `hotReload` capability | No | `cap_hot_reload` |
| `module.reduce_motion` | Module | `false` | Combined with `ANIMATOR_DURATION_SCALE` | No | `cap_ui_local` |
| `module.auto_force_stop` | Module | `true` | Root force-stop WhatsApp after successful apply with changes | No | `cap_core` |
