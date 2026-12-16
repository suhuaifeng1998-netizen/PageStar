package org.matane.mobile

import android.app.Application
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.FoldingFeature
import kotlinx.coroutines.*
import org.matane.mobile.engine.SourceEngine
import org.matane.mobile.reader.ReaderScreen
import org.matane.mobile.ui.MataneScreen
import org.matane.mobile.switching.SourcePicker

class MataneApp:Application() {
    val scope=CoroutineScope(Dispatchers.IO + SupervisorJob())
    val store by lazy { MobileStore(this) }
    internal val imports by lazy { org.matane.mobile.providers.ExtraCatalog(this) }
    internal val engine by lazy { ManualRoutes(SourceEngine(this),imports) }
    val files by lazy { LibraryFiles(this) }
    internal val discovery by lazy { Discovery(this,engine) }
    internal val tracker by lazy { ShelfTracker(this) }
    override fun onCreate() {
        super.onCreate()
        scheduleMaintenance(this)
    }
}

class MainActivity:ComponentActivity(){
    private val model by viewModels<LibraryModel>()
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val session by model.reader.collectAsStateWithLifecycle()
            val picker by model.picker.collectAsStateWithLifecycle()
            val conf=LocalConfiguration.current
            var fold by remember {mutableStateOf(false)}
            LaunchedEffect(Unit){
                WindowInfoTracker.getOrCreate(this@MainActivity).windowLayoutInfo(this@MainActivity).collect { layout ->
                    fold=layout.displayFeatures.any{it is FoldingFeature}
                }
            }
            val portrait=conf.smallestScreenWidthDp<600 && !fold
            LaunchedEffect(portrait,state.prefs.tabletOrientation) {
                val desired=when {
                    portrait -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    state.prefs.tabletOrientation==TabletOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    state.prefs.tabletOrientation==TabletOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    else -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                }
                if(requestedOrientation!=desired) requestedOrientation=desired
            }
            val dark=when(state.prefs.theme){
                ThemeChoice.SYSTEM->isSystemInDarkTheme()
                ThemeChoice.LIGHT->false
                ThemeChoice.DARK->true
            }
            val colors=when {
                Build.VERSION.SDK_INT>=31 && state.prefs.dynamicColor -> if(dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
                dark -> darkColorScheme(primary=Color(0xFFC8B5FF),onPrimary=Color(0xFF2D176A),
                    primaryContainer=Color(0xFF47328C),secondaryContainer=Color(0xFF39305C),onSecondaryContainer=Color(0xFFE9E1FF),
                    background=Color(0xFF13111F),surface=Color(0xFF161422),surfaceContainer=Color(0xFF211E32))
                else -> lightColorScheme(primary=Color(0xFF603AD6),onPrimary=Color.White,
                    primaryContainer=Color(0xFFE8DFFF),secondaryContainer=Color(0xFFE9E2FF),onSecondaryContainer=Color(0xFF38266E),
                    background=Color(0xFFFBFAFF),surface=Color(0xFFFBFAFF),surfaceContainer=Color(0xFFF0EDFC))
            }
            SideEffect {
                val controller=androidx.core.view.WindowCompat.getInsetsController(window,window.decorView)
                if(session==null) {
                    controller.isAppearanceLightStatusBars=!dark
                    controller.isAppearanceLightNavigationBars=!dark
                }
            }
            MaterialTheme(colorScheme=colors) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize()) {
                        MataneScreen(state,model,active=session==null && picker==null)
                        org.matane.mobile.update.AutoCheck(session==null && picker==null)
                        session?.let { s ->
                            key(s.book.id) {
                                val actions=remember(s.book.id){model.readerActions(s)}
                                val count by model.lookAhead.collectAsStateWithLifecycle()
                                ReaderScreen(s.copy(favorite=state.shelf.any{it.book.id==s.book.id && it.favorite},prefetchPages=if(picker==null) count else 0),actions,
                                    onSourcePicker={model.openSourcePicker(s.book,it)})
                            }
                        }
                        picker?.let { request ->
                            SourcePicker(request.book, request.position, request.chapterName,
                                state.sources.filter(state::searchable), (application as MataneApp).engine,
                                model::acceptSource,model::dismissPicker)
                        }
                    }
                }
            }
        }
    }
}
