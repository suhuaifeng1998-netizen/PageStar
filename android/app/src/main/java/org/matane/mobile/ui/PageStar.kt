package org.matane.mobile.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.matane.mobile.BuildConfig
import org.matane.mobile.R

@Composable
internal fun shelfTint() = MaterialTheme.colorScheme.primary.copy(
    alpha=if(MaterialTheme.colorScheme.surface.luminance()<.35f) .12f else .095f
)

@Composable
internal fun ShelfBackdrop(modifier:Modifier) {
    val palette=MaterialTheme.colorScheme
    val ink=palette.primary
    val topTint=shelfTint()
    val dark=palette.surface.luminance()<.35f
    Box(modifier.clipToBounds().drawWithCache {
        val w=size.width
        val h=size.height
        val unit=minOf(w,540.dp.toPx())
        val base=Brush.verticalGradient(listOf(topTint,
            Color.Transparent),endY=minOf(h*.55f,260.dp.toPx()))
        val glow=Brush.radialGradient(listOf(ink.copy(alpha=if(dark) .14f else .10f),Color.Transparent),
            center=Offset(w-unit*.19f,h-unit*.16f),radius=unit*.64f)
        val stars=Path()
        fun star(x:Float,y:Float,r:Float) {
            stars.moveTo(x,y-r)
            stars.quadraticTo(x,y,x+r,y)
            stars.quadraticTo(x,y,x,y+r)
            stars.quadraticTo(x,y,x-r,y)
            stars.quadraticTo(x,y,x,y-r)
        }
        star(w-unit*.48f,h-unit*.33f,unit*.021f)
        star(w-unit*.12f,h-unit*.54f,unit*.014f)
        star(w-unit*.58f,h-unit*.18f,unit*.01f)
        star(135.dp.toPx(),18.dp.toPx(),6.dp.toPx())
        val orbit=Path().apply {
            moveTo(w-unit*.73f,h+2f)
            cubicTo(w-unit*.60f,h-unit*.41f,w+unit*.24f,h-unit*.47f,w+unit*.04f,h-unit*.14f)
            moveTo(-10.dp.toPx(),83.dp.toPx())
            quadraticTo(w*.48f,54.dp.toPx(),w+12.dp.toPx(),104.dp.toPx())
        }
        val line=Stroke(.9.dp.toPx())
        onDrawBehind {
            drawRect(base)
            drawRect(glow)
            drawPath(orbit,ink.copy(alpha=.13f),style=line)
            drawPath(stars,ink.copy(alpha=.24f))
        }
    }) {
        Image(painterResource(R.drawable.star_book),null,
            Modifier.align(Alignment.BottomEnd).padding(end=10.dp,bottom=12.dp)
                .widthIn(max=250.dp).fillMaxWidth(.48f).aspectRatio(1f),alpha=if(dark) .12f else .16f)
    }
}

@Composable
internal fun ShelfBrand(count:Int,privateOpen:Boolean=false, actions:@Composable RowScope.()->Unit) {
    val wide=androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp>=840
    Row(Modifier.fillMaxWidth().heightIn(min=if(wide)88.dp else 76.dp).padding(start=if(wide)22.dp else 14.dp,end=if(wide)14.dp else 4.dp),
        verticalAlignment=Alignment.CenterVertically) {
        if(count>0 && !privateOpen) {
            Image(painterResource(R.drawable.star_book),null,Modifier.size(36.dp))
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(if(privateOpen)"隐私分组" else "书架",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,maxLines=1)
            Caption("共 $count 部")
        }
        Row(horizontalArrangement=Arrangement.spacedBy(if(wide)8.dp else 0.dp),verticalAlignment=Alignment.CenterVertically){actions()}
    }
}

@Composable
internal fun PageStarProfile(favorites: Int) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(
        listOf(colors.primary.copy(alpha = .10f), Color.Transparent)
    )).padding(horizontal = 20.dp, vertical = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.pagestar), null, Modifier.size(52.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Caption("v${BuildConfig.VERSION_NAME}   ·   $favorites 部收藏")
        }
    }
}

@Composable
internal fun PageStarShelf(search: () -> Unit) {
    val color = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.widthIn(max = 300.dp).fillMaxWidth().aspectRatio(1.7f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha=.16f), Color.Transparent),
                    radius = h * .5f), radius = h * .5f)
                rotate(-14f) {
                    drawOval(color.copy(alpha=.23f), Offset(.08f*w,.24f*h),
                        androidx.compose.ui.geometry.Size(.84f*w,.52f*h),style=Stroke(1.dp.toPx()))
                }
                fun sparkle(x: Float, y: Float, r: Float, tint: Color) {
                    val a=w*x
                    val b=h*y
                    val radius=r*w
                    val p=Path().apply {
                        moveTo(a,b-radius)
                        quadraticTo(a,b,a+radius,b)
                        quadraticTo(a,b,a,b+radius)
                        quadraticTo(a,b,a-radius,b)
                        quadraticTo(a,b,a,b-radius)
                    }
                    drawPath(p,tint)
                }
                sparkle(.18f,.35f,.031f,color)
                sparkle(.86f,.66f,.038f,Color(0xFFFFAF31))
                sparkle(.77f,.17f,.02f,color)
                drawCircle(color.copy(alpha=.7f),2.dp.toPx(),Offset(w*.29f,h*.81f))
            }
            Image(painterResource(R.drawable.star_book),null,Modifier.fillMaxHeight(.74f))
        }
        Text(stringResource(R.string.app_name), style=MaterialTheme.typography.headlineSmall,
            textAlign=TextAlign.Center, fontWeight=FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.brand_line),style=MaterialTheme.typography.bodyMedium,
            textAlign=TextAlign.Center, color=MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        Button(search, contentPadding = PaddingValues(horizontal=28.dp,vertical=12.dp)) {
            Icon(Icons.Rounded.Search,null,Modifier.size(19.dp))
            Spacer(Modifier.width(8.dp))
            Text("搜索漫画")
        }
        Spacer(Modifier.height(28.dp))
    }
}
