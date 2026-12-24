package com.crispvanelabs.silldocket.ui.composer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.crispvanelabs.silldocket.data.ingest.ParsedProductMetadata
import com.crispvanelabs.silldocket.data.media.SillDocketImageLoader
import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import com.crispvanelabs.silldocket.domain.model.WishlistValidators
import com.crispvanelabs.silldocket.ui.theme.SillDocketButton
import com.crispvanelabs.silldocket.ui.theme.dismissKeyboardOnOutsideInteraction
import java.time.LocalDate

data class WishlistPostDraft(
    val existingId: String?,
    val existingCreatedAtEpochMs: Long?,
    val title: String,
    val productUrl: String,
    val merchantName: String,
    val imageUrl: String?,
    val price: PriceMoney?,
    val tags: List<String>,
    val targetBuyDate: LocalDate?,
    val isPinned: Boolean
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WishlistPostComposerDialog(
    initialPost: WishlistPost?,
    prefilledMetadata: ParsedProductMetadata? = null,
    onDismiss: () -> Unit,
    onSave: (WishlistPostDraft) -> Unit
) {
    val bgColor = MaterialTheme.colorScheme.background
    val fgColor = MaterialTheme.colorScheme.onBackground
    val context = LocalContext.current
    val imageLoader = remember(context) { SillDocketImageLoader.get(context) }

    val seedKey = initialPost?.id ?: prefilledMetadata?.productUrl
    var title by remember(seedKey) {
        mutableStateOf(initialPost?.title ?: prefilledMetadata?.title.orEmpty())
    }
    var productUrl by remember(seedKey) {
        mutableStateOf(initialPost?.productUrl ?: prefilledMetadata?.productUrl.orEmpty())
    }
    var merchantName by remember(seedKey) {
        mutableStateOf(initialPost?.merchantName ?: prefilledMetadata?.merchantName.orEmpty())
    }
    var imageUrl by remember(seedKey) {
        mutableStateOf(initialPost?.imageUrl ?: prefilledMetadata?.imageUrl.orEmpty())
    }
    var priceText by remember(seedKey) {
        mutableStateOf(
            initialPost?.price?.toBigDecimal()?.toPlainString()
                ?: prefilledMetadata?.price?.toBigDecimal()?.toPlainString()
                ?: ""
        )
    }
    var currencyCode by remember(seedKey) {
        mutableStateOf(
            initialPost?.price?.currencyCode
                ?: prefilledMetadata?.currencyCode
                ?: "AUD"
        )
    }
    var tagsText by remember(seedKey) {
        mutableStateOf(initialPost?.tags?.joinToString(", ").orEmpty())
    }
    var targetDateText by remember(seedKey) {
        mutableStateOf(WishlistValidators.formatTargetBuyDate(initialPost?.targetBuyDate))
    }
    var isPinned by remember(seedKey) { mutableStateOf(initialPost?.isPinned ?: false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = fgColor,
        unfocusedTextColor = fgColor,
        focusedBorderColor = fgColor,
        unfocusedBorderColor = fgColor,
        focusedLabelColor = fgColor,
        unfocusedLabelColor = fgColor,
        cursorColor = fgColor
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .dismissKeyboardOnOutsideInteraction()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            shape = RoundedCornerShape(12.dp),
            color = bgColor,
            border = BorderStroke(2.dp, fgColor)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (initialPost == null) "New Wishlist Post" else "Edit Wishlist Post",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = fgColor
                )

                prefilledMetadata?.noticeMessage?.let { notice ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = bgColor,
                        border = BorderStroke(1.5.dp, fgColor)
                    ) {
                        Text(
                            text = notice,
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = fgColor
                        )
                    }
                }

                errorMessage?.let { msg ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = bgColor,
                        border = BorderStroke(1.5.dp, fgColor)
                    ) {
                        Text(
                            text = "Error: $msg",
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = fgColor
                        )
                    }
                }

                if (WishlistValidators.isSafeWebUrl(imageUrl)) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = bgColor,
                        border = BorderStroke(1.5.dp, fgColor)
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(imageUrl.trim())
                                .crossfade(false)
                                .build(),
                            imageLoader = imageLoader,
                            contentDescription = "Product preview image",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        errorMessage = null
                    },
                    label = { Text("Product Title *") },
                    singleLine = true,
                    colors = textFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = productUrl,
                    onValueChange = { newUrl ->
                        productUrl = newUrl
                        errorMessage = null
                        if (merchantName.isBlank() && WishlistValidators.isSafeWebUrl(newUrl)) {
                            merchantName = WishlistValidators.inferMerchantFromUrl(newUrl)
                        }
                    },
                    label = { Text("Product Link (https://...) *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    colors = textFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = merchantName,
                    onValueChange = {
                        merchantName = it
                        errorMessage = null
                    },
                    label = { Text("Merchant Store Name *") },
                    singleLine = true,
                    colors = textFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = imageUrl,
                    onValueChange = {
                        imageUrl = it
                        errorMessage = null
                    },
                    label = { Text("Product Image URL (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    colors = textFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = {
                            priceText = it
                            errorMessage = null
                        },
                        label = { Text("Price (optional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = textFieldColors,
                        modifier = Modifier.weight(1.4f)
                    )
                    OutlinedTextField(
                        value = currencyCode,
                        onValueChange = {
                            currencyCode = it.uppercase().take(3)
                            errorMessage = null
                        },
                        label = { Text("ISO Code") },
                        singleLine = true,
                        colors = textFieldColors,
                        modifier = Modifier.weight(0.9f)
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PriceMoney.COMMON_CURRENCIES.forEach { code ->
                        SillDocketButton(
                            label = code,
                            isSelected = currencyCode.equals(code, ignoreCase = true),
                            onClick = { currencyCode = code }
                        )
                    }
                }

                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    label = { Text("Tags (comma-separated, e.g. audio, desk)") },
                    singleLine = true,
                    colors = textFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = targetDateText,
                    onValueChange = {
                        targetDateText = it
                        errorMessage = null
                    },
                    label = { Text("Target Buy Date (YYYY-MM-DD, optional)") },
                    singleLine = true,
                    colors = textFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                SillDocketButton(
                    label = if (isPinned) "Pinned to Top" else "Pin to Top",
                    isSelected = isPinned,
                    onClick = { isPinned = !isPinned },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SillDocketButton(
                        label = "Cancel",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                    SillDocketButton(
                        label = "Save Post",
                        isSelected = true,
                        onClick = {
                            val cleanTitle = title.trim()
                            val cleanUrl = productUrl.trim()
                            val cleanMerchant = merchantName.trim()
                            val cleanImageUrl = imageUrl.trim()
                            val cleanPrice = priceText.trim()
                            val cleanCurrency = currencyCode.trim().uppercase()
                            val cleanDate = targetDateText.trim()

                            when {
                                cleanTitle.isEmpty() -> {
                                    errorMessage = "Please enter a product title."
                                }
                                !WishlistValidators.isSafeWebUrl(cleanUrl) -> {
                                    errorMessage = "Please enter a valid public http:// or https:// product URL."
                                }
                                cleanMerchant.isEmpty() -> {
                                    errorMessage = "Please enter the merchant store name."
                                }
                                cleanImageUrl.isNotEmpty() && !WishlistValidators.isSafeWebUrl(cleanImageUrl) -> {
                                    errorMessage = "Product image URL must be a valid public http:// or https:// URL."
                                }
                                cleanPrice.isNotEmpty() && PriceMoney.parse(cleanPrice, cleanCurrency) == null -> {
                                    errorMessage = "Price must be a valid non-negative number (e.g. 149.95)."
                                }
                                cleanPrice.isNotEmpty() && cleanCurrency.length != 3 -> {
                                    errorMessage = "Currency code must be a 3-letter ISO code (e.g. AUD, USD)."
                                }
                                cleanDate.isNotEmpty() && WishlistValidators.parseTargetBuyDate(cleanDate) == null -> {
                                    errorMessage = "Target buy date must use YYYY-MM-DD format (e.g. 2027-03-15)."
                                }
                                else -> {
                                    onSave(
                                        WishlistPostDraft(
                                            existingId = initialPost?.id,
                                            existingCreatedAtEpochMs = initialPost?.createdAtEpochMs,
                                            title = cleanTitle,
                                            productUrl = cleanUrl,
                                            merchantName = cleanMerchant,
                                            imageUrl = cleanImageUrl.ifEmpty { null },
                                            price = PriceMoney.parse(cleanPrice, cleanCurrency),
                                            tags = WishlistValidators.parseTagsInput(tagsText),
                                            targetBuyDate = WishlistValidators.parseTargetBuyDate(cleanDate),
                                            isPinned = isPinned
                                        )
                                    )
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
