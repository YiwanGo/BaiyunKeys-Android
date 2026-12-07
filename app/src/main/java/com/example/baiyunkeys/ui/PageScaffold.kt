package com.example.baiyunkeys.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.baiyunkeys.ui.theme.BaiyunTheme

/**
 * 一页的骨架：顶部工具栏 + 紧贴其下的大标题 + 可滚动的卡片列。
 *
 * 对照 iOS 的 `NavigationStack { ScrollView { VStack(spacing: 18) } }`
 * 加 `.navigationTitle(…)` + `.navigationBarTitleDisplayMode(.large)`。
 *
 * 关键对齐点：iOS 的大标题是**紧贴图标行下方**的，滚动时才滑走、由栏里的
 * 居中标题接替。Material 3 的 `LargeTopAppBar` 把大标题排在栏底部（约 152dp），
 * 图标和大标题之间会空出一大截——和 iOS 不符。所以这里不用 LargeTopAppBar，
 * 改用普通 [TopAppBar] + 内容区顶部自己画大标题，滚动超过阈值后换成栏内小标题。
 *
 * 卡片间距 18、左右 pagePadding、顶部 4、底部 32，都照 iOS 的数值。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageScaffold(
    title: String,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable () -> Unit = {},
    overlay: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = BaiyunTheme.colors
    val scrollState = rememberScrollState()
    // 大标题滑出视区（约 40dp）后，栏里换成居中的小标题并露出底部分隔线
    val collapsed by remember {
        derivedStateOf { scrollState.value > 40 }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            containerColor = colors.background,
            // 底部的 Tab 栏由 RootScreen 的 Scaffold 负责，这里不要再算一遍系统栏
            contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
            topBar = {
                Box {
                    TopAppBar(
                        title = {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (collapsed) {
                                    Text(
                                        text = title,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary,
                                    )
                                }
                            }
                        },
                        navigationIcon = navigationIcon,
                        actions = { actions() },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = colors.background,
                            scrolledContainerColor = colors.surface,
                            titleContentColor = colors.textPrimary,
                        ),
                    )
                    // iOS 导航栏滚动后底部有一条细线；收起后才显示
                    if (collapsed) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(colors.separator),
                        )
                    }
                }
            },
        ) { insets ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(insets)
                    .verticalScroll(scrollState)
                    .padding(
                        start = BaiyunTheme.dimens.pagePadding,
                        end = BaiyunTheme.dimens.pagePadding,
                        top = 4.dp,
                        bottom = 32.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                // iOS 的大标题就在图标行正下方、和卡片一起滚动，滑走后由栏内标题接替
                Text(
                    text = title,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                )
                content()
            }
        }

        // 提示条浮在最上面。iOS 的 toast 在导航栏下方 50pt（overlay 加在
        // NavigationStack 内容上，内容从导航栏下方算起）；安卓这个 Box 在
        // Scaffold 外面，得自己加上状态栏 + TopAppBar(56dp) 才能对齐那个高度。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 56.dp + 50.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            overlay()
        }
    }
}

/** 顶栏图标按钮的统一尺寸。左右各三个，用 M3 默认的 48dp 窄屏会挤。 */
val ToolbarIconSize = 22.dp
val ToolbarButtonSize = 42.dp
