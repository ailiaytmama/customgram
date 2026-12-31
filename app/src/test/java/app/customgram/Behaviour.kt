package app.customgram

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import app.customgram.core.*
import app.customgram.ui.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [35], application = Application::class, qualifiers = "w412dp-h892dp-xhdpi")
class Behaviour {
    @get:Rule val rule = createComposeRule()
    private val now = (System.currentTimeMillis() / 1000).toInt()
    private fun m(i: Int, out: Boolean = false) = MsgUi(i.toLong(), 1, out, "сообщение $i", "21:47", now)
    private fun room(ids: IntProgression, loading: Boolean = false, ready: Boolean = true) = OpenUi(1, "Лёха", "в сети", Kind.Person, null, ids.map { m(it) }, loading = loading, ready = ready)
    private fun start(theme: Theme = Theme.Own) { loadArt(RuntimeEnvironment.getApplication()); Style.set { Cfg(theme = theme, motion = false) }; Tg.auth.value = Auth.Ready; Tg.conn.value = Conn.Ready; Nav.tab.value = Tab.Chats; Nav.stack.clear(); Tg.open.value = null
        Tg.folders.value = listOf(FolderUi(0, "Все"), FolderUi(1, "Личные")); Tg.lists.value = mapOf(0 to listOf(ChatUi(1, "Лёха", "привет", "21:47")), 1 to listOf(ChatUi(2, "Мама", "хлеб", "20:00"))); rule.setContent { Root() } }

    /** The bug from 0.1: the list held on to the loading row and opened at old messages. */
    @Test fun opensAtTheNewestMessage() { start(); Tg.open.value = room(1..0, true, false); Nav.push(Page.Chat(1)); rule.waitForIdle()
        Tg.open.value = room(100 downTo 100, true); rule.waitForIdle(); Tg.open.value = room(100 downTo 51, true); rule.waitForIdle(); Tg.open.value = room(100 downTo 1); rule.waitForIdle()
        rule.onNodeWithText("сообщение 100", substring = true).assertIsDisplayed(); rule.onNodeWithText("сообщение 1").assertDoesNotExist() }
    @Test fun newMessageStaysInView() { start(); Tg.open.value = room(50 downTo 1); Nav.push(Page.Chat(1)); rule.waitForIdle(); Tg.open.value = room(51 downTo 1); rule.waitForIdle(); rule.onNodeWithText("сообщение 51").assertIsDisplayed() }
    @Test fun readingOldMessagesIsNotInterrupted() { start(); Tg.open.value = room(90 downTo 1); Nav.push(Page.Chat(1)); rule.waitForIdle(); rule.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("сообщение 90"))).performScrollToIndex(40); rule.waitForIdle(); Tg.open.value = room(91 downTo 1); rule.waitForIdle(); rule.onNodeWithText("сообщение 91").assertDoesNotExist() }
    @Test fun swipeRightGoesBack() { start(); Tg.open.value = room(30 downTo 1); Nav.push(Page.Chat(1)); rule.waitForIdle(); rule.onRoot().performTouchInput { swipe(Offset(200f, 900f), Offset(760f, 910f), 160) }; rule.waitForIdle(); assertTrue(Nav.stack.isEmpty()) }
    @Test fun shortSwipeReturns() { start(); Tg.open.value = room(30 downTo 1); Nav.push(Page.Chat(1)); rule.waitForIdle(); rule.onRoot().performTouchInput { down(Offset(200f, 900f)); repeat(12) { advanceEventTime(30); moveBy(Offset(10f, 0f)) }; advanceEventTime(400); moveBy(Offset(0f, 0f)); up() }; rule.waitForIdle(); assertEquals(1, Nav.stack.size); assertEquals(1f, Nav.stack[0].p.value, .01f) }
    @Test fun swipeLeftReplies() { start(); Tg.open.value = room(30 downTo 1); Nav.push(Page.Chat(1)); rule.waitForIdle(); rule.onNodeWithText("сообщение 30").performTouchInput { swipe(center, center - Offset(420f, 0f), 300) }; rule.waitForIdle(); rule.onNodeWithText("Ответ").assertIsDisplayed(); assertEquals(1, Nav.stack.size) }
    @Test fun swipeChangesFolder() { start(); rule.waitForIdle(); rule.onNodeWithText("Лёха").assertIsDisplayed(); rule.onRoot().performTouchInput { swipe(Offset(700f, 1100f), Offset(120f, 1100f), 180) }; rule.waitForIdle(); rule.onNodeWithText("Мама").assertIsDisplayed(); assertEquals(1, Tg.folder.value) }
    @Test fun tapSwitchesToRoundVideo() { start(); Tg.open.value = room(3 downTo 1); Nav.push(Page.Chat(1)); rule.waitForIdle(); rule.onNodeWithContentDescription("записать голосовое", substring = true).performTouchInput { down(center); advanceEventTime(60); up() }; rule.waitForIdle(); assertTrue(Style.cfg.value.noteFirst); rule.onNodeWithContentDescription("записать кружок", substring = true).assertExists() }
    @Test fun longPressOpensMenuAndSelects() { start(); Tg.open.value = room(9 downTo 1); Nav.push(Page.Chat(1)); rule.waitForIdle(); rule.onNodeWithText("сообщение 5").performTouchInput { longClick() }; rule.waitForIdle(); rule.onNodeWithText("Переслать").assertIsDisplayed(); rule.onNodeWithText("Выбрать").performClick(); rule.waitForIdle(); rule.onNodeWithContentDescription("Отменить выбор").assertIsDisplayed() }
    @Test fun cigaretteBurnsAndDropsAsh() { val s = CigState(); var drops = 0; var was = false; repeat(60 * 60) { s.step(1 / 60f, 12.5f, 420f); val f = s.fall >= 0f; if (f && !was) drops++; was = f }; assertTrue("${s.burned}", s.burned in 250f..420f); assertTrue("drops $drops", drops in 1..4) }
    @Test fun everyPageOpens() { start(Theme.Pendant); for (p in listOf("style", "me", "chats", "notify", "privacy", "blocked", "devices", "data", "folders", "folder:0", "update")) { Nav.stack.clear(); Nav.push(Page.Prefs(p)); rule.waitForIdle() }; for (p in listOf(Page.Profile(1), Page.Topics(1, "Темы"), Page.Folder(-1, "Архив"), Page.New(true), Page.New(false))) { Nav.stack.clear(); Nav.push(p); rule.waitForIdle() } }
}
