package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.auth.AuthScreen
import com.example.auth.signOut
import com.example.data.FolderRepository
import com.example.data.GroceryAndUserRepository
import com.example.data.RecipeRepository
import com.example.firebase.configureAppCheck
import com.example.model.UiState
import com.example.ui.components.SharedRecipePreviewDialog
import com.example.ui.screens.CookingModeScreen
import com.example.ui.screens.FolderDetailScreen
import com.example.ui.screens.FoldersScreen
import com.example.ui.screens.GroceryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ImportRecipeScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.RecipeDetailScreen
import com.example.ui.screens.RecipeLibraryScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.theme.SimmerTheme
import com.example.util.RecipeMath
import com.example.viewmodel.SimmerViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

sealed interface PendingIntentAction {
    data class ShareText(val url: String, val caption: String) : PendingIntentAction
    data class ShareImage(val uri: Uri) : PendingIntentAction
    data class OpenSharedRecipe(val shareId: String) : PendingIntentAction
    data class JoinFolderInvite(val code: String) : PendingIntentAction
    data class JoinGroceryInvite(val code: String) : PendingIntentAction
}

private data class TopNavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val TOP_NAV_ITEMS = listOf(
    TopNavItem("home", "Home", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    TopNavItem("recipes", "Recipes", Icons.Filled.RestaurantMenu, Icons.Outlined.RestaurantMenu, "nav_recipes"),
    TopNavItem("folders", "Folders", Icons.Filled.Folder, Icons.Outlined.Folder, "nav_folders"),
    TopNavItem("grocery", "Grocery", Icons.Filled.ShoppingBag, Icons.Outlined.ShoppingBag, "nav_grocery"),
    TopNavItem("profile", "Profile", Icons.Filled.Person, Icons.Outlined.Person, "nav_profile")
)

class MainActivity : ComponentActivity() {
    private var pendingAction by mutableStateOf<PendingIntentAction?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Initialize Firebase App Check before any Compose or ViewModel touches Firebase.
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        pendingAction = parseIncomingIntent(intent)

        setContent {
            var currentUserId by remember { mutableStateOf(Firebase.auth.currentUser?.uid) }

            DisposableEffect(Unit) {
                val listener = FirebaseAuth.AuthStateListener { auth ->
                    currentUserId = auth.currentUser?.uid
                }
                Firebase.auth.addAuthStateListener(listener)
                onDispose { Firebase.auth.removeAuthStateListener(listener) }
            }

            val uid = currentUserId
            if (uid == null) {
                SimmerTheme {
                    AuthScreen(
                        onAuthSuccess = {
                            currentUserId = Firebase.auth.currentUser?.uid
                        }
                    )
                }
            } else {
                key(uid) {
                    val appContext = applicationContext
                    val viewModel: SimmerViewModel = viewModel(
                        key = uid,
                        factory = viewModelFactory {
                            initializer {
                                val db = FirebaseFirestore.getInstance(
                                    appContext.getString(R.string.firestore_database_id)
                                )
                                SimmerViewModel(
                                    currentUserId = uid,
                                    recipeRepo = RecipeRepository(db),
                                    folderRepo = FolderRepository(db),
                                    groceryUserRepo = GroceryAndUserRepository(db)
                                )
                            }
                        }
                    )
                    SimmerAppShell(
                        currentUserId = uid,
                        viewModel = viewModel,
                        pendingAction = pendingAction,
                        onConsumePendingAction = { pendingAction = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseIncomingIntent(intent)?.let { pendingAction = it }
    }

    private fun parseIncomingIntent(intent: Intent?): PendingIntentAction? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                val type = intent.type.orEmpty()
                if (type.startsWith("text/")) {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                    val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
                    val combined = listOf(subject, sharedText).filter { it.isNotBlank() }.joinToString("\n")
                    val extractedUrl = RecipeMath.extractFirstUrl(combined).orEmpty()
                    val caption = if (extractedUrl.isNotBlank()) {
                        combined.replace(extractedUrl, "").trim()
                    } else {
                        combined.trim()
                    }
                    if (extractedUrl.isNotBlank() || caption.isNotBlank()) {
                        PendingIntentAction.ShareText(url = extractedUrl, caption = caption)
                    } else null
                } else if (type.startsWith("image/")) {
                    val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(Intent.EXTRA_STREAM)
                    }
                    uri?.let { PendingIntentAction.ShareImage(it) }
                } else null
            }

            Intent.ACTION_VIEW -> {
                val data = intent.data ?: return null
                if (data.scheme == "simmer") {
                    val id = data.lastPathSegment.orEmpty()
                    when (data.host) {
                        "recipe" -> if (id.isNotBlank()) PendingIntentAction.OpenSharedRecipe(id) else null
                        "invite" -> if (id.isNotBlank()) PendingIntentAction.JoinFolderInvite(id) else null
                        "grocery" -> if (id.isNotBlank()) PendingIntentAction.JoinGroceryInvite(id) else null
                        else -> null
                    }
                } else {
                    val url = data.toString()
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        PendingIntentAction.ShareText(url = url, caption = "")
                    } else null
                }
            }

            else -> null
        }
    }
}

@Composable
private fun SimmerAppShell(
    currentUserId: String,
    viewModel: SimmerViewModel,
    pendingAction: PendingIntentAction?,
    onConsumePendingAction: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val recipesState by viewModel.recipesState.collectAsStateWithLifecycle()
    val recipeStates by viewModel.recipeStates.collectAsStateWithLifecycle()
    val foldersState by viewModel.foldersState.collectAsStateWithLifecycle()
    val groceryListsState by viewModel.groceryListsState.collectAsStateWithLifecycle()
    val selectedGroceryListId by viewModel.selectedGroceryListId.collectAsStateWithLifecycle()
    val activeGroceryItems by viewModel.activeGroceryItems.collectAsStateWithLifecycle()
    val activeFolderMembers by viewModel.activeFolderMembers.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val sharedRecipePreview by viewModel.sharedRecipePreview.collectAsStateWithLifecycle()

    val allRecipes = (recipesState as? UiState.Success)?.data.orEmpty()
    val allFolders = (foldersState as? UiState.Success)?.data.orEmpty()

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route.orEmpty()
    val isTopLevelRoute = currentRoute in TOP_NAV_ITEMS.map { it.route }

    val snackbarHostState = remember { SnackbarHostState() }
    var pendingSharedImageUri by remember { mutableStateOf<Uri?>(null) }
    var openCreateFolderDialog by remember { mutableStateOf(false) }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    LaunchedEffect(pendingAction) {
        when (val action = pendingAction) {
            is PendingIntentAction.ShareText -> {
                viewModel.prefillImport(action.url, action.caption)
                navController.navigate("import") { launchSingleTop = true }
                onConsumePendingAction()
            }

            is PendingIntentAction.ShareImage -> {
                viewModel.clearImportDraft()
                pendingSharedImageUri = action.uri
                navController.navigate("import") { launchSingleTop = true }
                onConsumePendingAction()
            }

            is PendingIntentAction.OpenSharedRecipe -> {
                viewModel.loadSharedRecipe(action.shareId)
                onConsumePendingAction()
            }

            is PendingIntentAction.JoinFolderInvite -> {
                viewModel.joinFolderByCode(action.code)
                navController.navigate("folders") { launchSingleTop = true }
                onConsumePendingAction()
            }

            is PendingIntentAction.JoinGroceryInvite -> {
                viewModel.joinGroceryListByCode(action.code)
                navController.navigate("grocery") { launchSingleTop = true }
                onConsumePendingAction()
            }

            null -> Unit
        }
    }

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openImportScreen() {
        viewModel.clearImportDraft()
        navController.navigate("import") { launchSingleTop = true }
    }

    fun openManualEntry() {
        viewModel.startManualDraft(null)
        navController.navigate("import") { launchSingleTop = true }
    }

    SimmerTheme(themeMode = userProfile?.themeMode ?: "system") {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            val isWideScreen = maxWidth >= 600.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (isWideScreen && isTopLevelRoute) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.statusBars),
                        header = {
                            FloatingActionButton(
                                onClick = ::openImportScreen,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                shape = CircleShape,
                                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 2.dp),
                                modifier = Modifier
                                    .padding(top = 12.dp, bottom = 8.dp)
                                    .testTag("fab_add_recipe")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = "Add recipe")
                            }
                        }
                    ) {
                        TOP_NAV_ITEMS.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label, maxLines = 1) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = if (currentRoute.startsWith("cooking")) {
                        WindowInsets(0, 0, 0, 0)
                    } else {
                        WindowInsets.statusBars
                    },
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    floatingActionButtonPosition = FabPosition.Center,
                    floatingActionButton = {
                        if (!isWideScreen && isTopLevelRoute) {
                            FloatingActionButton(
                                onClick = ::openImportScreen,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                shape = CircleShape,
                                elevation = FloatingActionButtonDefaults.elevation(
                                    defaultElevation = 4.dp,
                                    pressedElevation = 6.dp
                                ),
                                modifier = Modifier
                                    .size(58.dp)
                                    .testTag("fab_add_recipe")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = "Add recipe",
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    },
                    bottomBar = {
                        if (!isWideScreen && isTopLevelRoute) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                            ) {
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 0.dp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .navigationBarsPadding()
                                        .height(68.dp)
                                ) {
                                    TOP_NAV_ITEMS.forEach { item ->
                                        val selected = currentRoute == item.route
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { navigateTopLevel(item.route) },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                    contentDescription = item.label
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = item.label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                            modifier = Modifier.testTag(item.testTag)
                                        )
                                    }
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = "home"
                        ) {
                            composable("home") {
                                HomeScreen(
                                    userProfile = userProfile,
                                    recipesState = recipesState,
                                    recipeStates = recipeStates,
                                    foldersState = foldersState,
                                    onOpenSearch = { navController.navigate("search") },
                                    onOpenImport = ::openImportScreen,
                                    onAddManual = ::openManualEntry,
                                    onCreateFolder = {
                                        openCreateFolderDialog = true
                                        navigateTopLevel("folders")
                                    },
                                    onOpenGrocery = { navigateTopLevel("grocery") },
                                    onOpenProfile = { navigateTopLevel("profile") },
                                    onOpenRecipe = { id -> navController.navigate("recipe/$id") },
                                    onOpenFolder = { id -> navController.navigate("folder/$id") },
                                    onToggleFavorite = viewModel::toggleFavorite,
                                    onViewAllRecipes = { navigateTopLevel("recipes") },
                                    onViewAllFolders = { navigateTopLevel("folders") }
                                )
                            }

                            composable("recipes") {
                                RecipeLibraryScreen(
                                    recipesState = recipesState,
                                    recipeStates = recipeStates,
                                    folders = allFolders,
                                    onOpenRecipe = { id -> navController.navigate("recipe/$id") },
                                    onToggleFavorite = viewModel::toggleFavorite,
                                    onOpenImport = ::openImportScreen
                                )
                            }

                            composable("folders") {
                                FoldersScreen(
                                    foldersState = foldersState,
                                    recipes = allRecipes,
                                    showCreateDialogInitially = openCreateFolderDialog,
                                    onCreateDialogHandled = { openCreateFolderDialog = false },
                                    onCreateFolder = viewModel::createFolder,
                                    onJoinFolderByCode = viewModel::joinFolderByCode,
                                    onOpenFolder = { id -> navController.navigate("folder/$id") }
                                )
                            }

                            composable("grocery") {
                                GroceryScreen(
                                    listsState = groceryListsState,
                                    activeListId = selectedGroceryListId,
                                    items = activeGroceryItems,
                                    onSelectList = viewModel::selectGroceryList,
                                    onCreateList = viewModel::createGroceryList,
                                    onRenameList = viewModel::renameGroceryList,
                                    onAddCustomItem = viewModel::addCustomGroceryItem,
                                    onUpdateItem = viewModel::updateGroceryItem,
                                    onToggleItem = viewModel::toggleGroceryItem,
                                    onDeleteItem = viewModel::deleteGroceryItem,
                                    onClearCompleted = viewModel::clearCompletedGroceryItems,
                                    onCreateInvite = viewModel::createGroceryInvite,
                                    onJoinByCode = viewModel::joinGroceryListByCode,
                                    onShowMessage = viewModel::showMessage
                                )
                            }

                            composable("profile") {
                                ProfileScreen(
                                    userProfile = userProfile,
                                    recipes = allRecipes,
                                    folders = allFolders,
                                    recipeStates = recipeStates,
                                    onUpdateSettings = viewModel::updateProfileSettings,
                                    onExportRecipes = viewModel::exportRecipesText,
                                    onDeleteAccount = {
                                        viewModel.deleteAccount {
                                            signOut(credentialManager, scope)
                                        }
                                    },
                                    onSignOut = { signOut(credentialManager, scope) }
                                )
                            }

                            composable(
                                route = "import?editingId={editingId}",
                                arguments = listOf(
                                    navArgument("editingId") {
                                        type = NavType.StringType
                                        nullable = true
                                        defaultValue = null
                                    }
                                )
                            ) { backStackEntry ->
                                val editingId = backStackEntry.arguments?.getString("editingId")
                                val existingRecipe = editingId?.let { id -> allRecipes.firstOrNull { it.id == id } }
                                ImportRecipeScreen(
                                    importState = importState,
                                    folders = allFolders,
                                    editingRecipeId = editingId,
                                    initialSelectedFolderIds = existingRecipe?.folderIds.orEmpty(),
                                    pendingSharedImageUri = pendingSharedImageUri,
                                    onConsumeSharedImageUri = { pendingSharedImageUri = null },
                                    onBack = {
                                        if (!importState.isExtracting) {
                                            viewModel.clearImportDraft()
                                        }
                                        navController.popBackStack()
                                    },
                                    onUrlChange = viewModel::updateImportUrl,
                                    onCaptionChange = viewModel::updateImportCaption,
                                    onStartAiImport = viewModel::runAiImport,
                                    onStartManual = { viewModel.startManualDraft(null) },
                                    onUpdateDraft = viewModel::updateDraft,
                                    onSaveRecipe = { folderIds ->
                                        viewModel.saveDraftAsRecipe(
                                            folderIds = folderIds,
                                            editingRecipeId = editingId,
                                            onSaved = { savedId ->
                                                navController.popBackStack()
                                                if (editingId == null) {
                                                    navController.navigate("recipe/$savedId")
                                                }
                                            }
                                        )
                                    },
                                    onClearDraft = viewModel::clearImportDraft
                                )
                            }

                            composable("search") {
                                SearchScreen(
                                    recipes = allRecipes,
                                    folders = allFolders,
                                    recipeStates = recipeStates,
                                    recentSearches = userProfile?.recentSearches.orEmpty(),
                                    onBack = { navController.popBackStack() },
                                    onSubmitSearch = viewModel::recordSearchQuery,
                                    onClearRecentSearches = viewModel::clearRecentSearches,
                                    onOpenRecipe = { id -> navController.navigate("recipe/$id") },
                                    onOpenFolder = { id -> navController.navigate("folder/$id") },
                                    onToggleFavorite = viewModel::toggleFavorite
                                )
                            }

                            composable(
                                route = "recipe/{recipeId}",
                                arguments = listOf(navArgument("recipeId") { type = NavType.StringType })
                            ) { backStackEntry ->
                                val recipeId = backStackEntry.arguments?.getString("recipeId").orEmpty()
                                val recipe = allRecipes.firstOrNull { it.id == recipeId }
                                RecipeDetailScreen(
                                    recipe = recipe,
                                    userState = recipeStates[recipeId],
                                    currentUserId = currentUserId,
                                    defaultMeasurementSystem = userProfile?.measurementSystem ?: "metric",
                                    folders = allFolders,
                                    onBack = { navController.popBackStack() },
                                    onRecordViewed = viewModel::recordViewed,
                                    onToggleFavorite = viewModel::toggleFavorite,
                                    onToggleIngredient = viewModel::toggleIngredientChecked,
                                    onToggleStep = viewModel::toggleStepCompleted,
                                    onResetProgress = viewModel::resetCookingProgress,
                                    onAddIngredientsToGrocery = viewModel::addIngredientsToGroceryList,
                                    onStartCookingMode = { id, servings, sys ->
                                        navController.navigate("cooking/$id/$servings/$sys")
                                    },
                                    onEditRecipe = { rec ->
                                        viewModel.startManualDraft(rec)
                                        navController.navigate("import?editingId=${rec.id}")
                                    },
                                    onDeleteRecipe = { id ->
                                        viewModel.deleteRecipe(id) {
                                            navController.popBackStack()
                                        }
                                    },
                                    onMoveToFolder = { rec, folder ->
                                        viewModel.addRecipesToFolder(listOf(rec.id), folder)
                                    },
                                    onShareRecipeLink = viewModel::shareRecipeLink,
                                    onShowMessage = viewModel::showMessage
                                )
                            }

                            composable(
                                route = "cooking/{recipeId}/{servings}/{system}",
                                arguments = listOf(
                                    navArgument("recipeId") { type = NavType.StringType },
                                    navArgument("servings") { type = NavType.IntType },
                                    navArgument("system") { type = NavType.StringType }
                                )
                            ) { backStackEntry ->
                                val recipeId = backStackEntry.arguments?.getString("recipeId").orEmpty()
                                val servings = backStackEntry.arguments?.getInt("servings") ?: 2
                                val system = backStackEntry.arguments?.getString("system") ?: "metric"
                                val recipe = allRecipes.firstOrNull { it.id == recipeId }
                                CookingModeScreen(
                                    recipe = recipe,
                                    userState = recipeStates[recipeId],
                                    servings = servings,
                                    measurementSystem = system,
                                    onToggleIngredient = viewModel::toggleIngredientChecked,
                                    onToggleStep = viewModel::toggleStepCompleted,
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable(
                                route = "folder/{folderId}",
                                arguments = listOf(navArgument("folderId") { type = NavType.StringType })
                            ) { backStackEntry ->
                                val folderId = backStackEntry.arguments?.getString("folderId").orEmpty()
                                val folder = allFolders.firstOrNull { it.id == folderId }
                                FolderDetailScreen(
                                    folder = folder,
                                    allFolders = allFolders,
                                    allRecipes = allRecipes,
                                    recipeStates = recipeStates,
                                    members = activeFolderMembers,
                                    currentUserId = currentUserId,
                                    onBack = { navController.popBackStack() },
                                    onObserveMembers = viewModel::observeMembersForFolder,
                                    onOpenRecipe = { id -> navController.navigate("recipe/$id") },
                                    onToggleFavorite = viewModel::toggleFavorite,
                                    onUpdateFolder = viewModel::updateFolder,
                                    onDeleteFolder = { id ->
                                        viewModel.deleteFolder(id) {
                                            navController.popBackStack()
                                        }
                                    },
                                    onAddRecipesToFolder = viewModel::addRecipesToFolder,
                                    onRemoveRecipeFromFolder = viewModel::removeRecipeFromFolder,
                                    onMoveRecipeBetweenFolders = viewModel::moveRecipeBetweenFolders,
                                    onCreateInvite = viewModel::createFolderInviteLink,
                                    onUpdateMemberRole = viewModel::updateFolderMemberRole,
                                    onRemoveMember = viewModel::removeFolderMember,
                                    onLeaveFolder = { f ->
                                        viewModel.leaveFolder(f) {
                                            navController.popBackStack()
                                        }
                                    },
                                    onShowMessage = viewModel::showMessage
                                )
                            }
                        }
                    }
                }
            }

            sharedRecipePreview?.let { snapshot ->
                SharedRecipePreviewDialog(
                    snapshot = snapshot,
                    onSaveToCookbook = { viewModel.saveSharedRecipeToMyLibrary(snapshot) },
                    onDismiss = viewModel::dismissSharedRecipePreview
                )
            }
        }
    }
}
