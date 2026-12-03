"""Guard the news API boundary, removed VPN features and section presentation."""
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
NEWS = (ROOT / "android/FluidNewsActivity.java").read_text()
LABS = (ROOT / "android/FluidLabsActivity.java").read_text()
OVERLAY = (ROOT / "scripts/apply_fluidgram.py").read_text()


class NewsAndSettings(unittest.TestCase):
    def test_joined_channel_reads_only(self):
        for marker in ("chat.broadcast", "ChatObject.isNotInChat(chat)", "!chat.restricted",
                       "TL_messages_getHistory", "message.peer_id.channel_id != channel.id",
                       "setCurrentAccount(account)", "checkCanOpenChat(args, this)",
                       "TL_messageMediaPaidMedia", "message.noforwards"):
            self.assertIn(marker, NEWS)
        for marker in ("searchPosts", "readHistory",
                       "sendMessage", "getMessagesViews", "uploadFile", "allow_paid_stars",
                       "registerReceiver", "postDelayed", "UserConfig.selectedAccount"):
            self.assertNotIn(marker, NEWS)

    def test_requests_are_limited_and_cancelled(self):
        for marker in ("CHANNEL_LIMIT = 12", "POSTS_PER_CHANNEL = 10", "request.limit = feed.recommended ? RECOMMENDED_POST_LIMIT : POSTS_PER_CHANNEL",
                       "getConnectionsManager().cancelRequest(requestId, true)",
                       "activeGeneration == generation", "bindRequestToGuid(requestId, classGuid)",
                       "RequestFlagDoNotWaitFloodWait", "loadedKeys.add(",
                       "feed.posts.sort(Comparator.comparingInt"):
            self.assertIn(marker, NEWS)
        self.assertIn("if (hasMainTabs && folderId == 0 && !onlySelect && communityId == 0)", OVERLAY)

    def test_recommendations_only_from_explicit_tab_and_public_sources(self):
        for marker in ('visible = subscriptionsFeed', 'tab(context, "Для вас", recommendationsFeed)',
                       'if (feed.recommended) {', 'new TLRPC.TL_channels_getChannelRecommendations()',
                       'response instanceof TLRPC.messages_Chats', 'if (isRecommended(chat) && unique.add(chat.id))',
                       'RECOMMENDED_CHANNEL_LIMIT = 8', 'RECOMMENDED_POST_LIMIT = 3',
                       'chat.left && !chat.kicked && !chat.deactivated && !chat.restricted',
                       '!TextUtils.isEmpty(ChatObject.getPublicUsername(chat))',
                       'if (!isActive(feed, activeGeneration)) return;',
                       'visible == feed && activeGeneration == generation'):
            self.assertIn(marker, NEWS)
        self.assertNotIn("TL_channels_joinChannel", NEWS)
        self.assertNotIn("isPremium(", NEWS)
        self.assertNotIn("getChannelRecommendations.flags", NEWS)
        self.assertNotIn("request.channel =", NEWS)

    def test_groups_are_rounded_and_vpn_is_gone(self):
        self.assertIn("group.setBackground(Theme.createRoundRectDrawable(dp(16)", LABS)
        self.assertIn("group.addView(t)", LABS)
        self.assertIn("Theme.key_windowBackgroundGray", LABS)
        for text in (LABS, OVERLAY):
            for token in ("com.wireguard", "FluidVpnTunnel", "FluidVlessProfile", "BIND_VPN_SERVICE"):
                self.assertNotIn(token, text)


if __name__ == "__main__":
    unittest.main()
