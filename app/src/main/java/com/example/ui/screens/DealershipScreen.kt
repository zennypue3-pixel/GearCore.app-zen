package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.GlobalCarCatalog
import com.example.model.CarClass
import com.example.model.CarSpec
import com.example.model.Country
import com.example.model.OwnedCar
import com.example.model.RentalPassOption
import com.example.ui.components.CarSpecsDialog
import com.example.ui.formatCore
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CarbonSurfaceVariant
import com.example.ui.theme.DarkTextOnCyan
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldCore
import com.example.ui.theme.MetalBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateMuted

@Composable
fun DealershipScreen(
    coreBalance: Double,
    ownedCars: List<OwnedCar>,
    nextRentalAllowedAtMs: Long,
    isMutating: Boolean,
    onBuyCar: (CarSpec) -> Unit,
    onRentCar: (CarSpec, RentalPassOption) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCountry by remember { mutableStateOf<Country?>(null) }
    var selectedClass by remember { mutableStateOf<CarClass?>(null) }
    var inspectingCar by remember { mutableStateOf<CarSpec?>(null) }
    val hasActiveRental = remember(ownedCars) { ownedCars.any { it.rentalPass } }

    val filteredCars = remember(searchQuery, selectedCountry, selectedClass) {
        GlobalCarCatalog.allCars.filter { car ->
            val matchesCountry = selectedCountry == null || car.country == selectedCountry
            val matchesClass = selectedClass == null || car.carClass == selectedClass
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                car.brand.contains(q, ignoreCase = true) ||
                car.model.contains(q, ignoreCase = true) ||
                car.country.displayName.contains(q, ignoreCase = true)
            matchesCountry && matchesClass && matchesQuery
        }.sortedBy { it.priceCore }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        // Search & Country / Class Filters
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(CarbonSurface)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search global makes, models, countries...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = ElectricCyan) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = MetalBorder,
                    focusedContainerColor = CarbonSurfaceVariant,
                    unfocusedContainerColor = CarbonSurfaceVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dealership_search_input")
            )

            // Country Filter Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedCountry == null,
                    onClick = { selectedCountry = null },
                    label = { Text("All Countries") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricCyan,
                        selectedLabelColor = DarkTextOnCyan
                    )
                )
                Country.entries.forEach { country ->
                    FilterChip(
                        selected = selectedCountry == country,
                        onClick = { selectedCountry = if (selectedCountry == country) null else country },
                        label = { Text("${country.code} · ${country.displayName}") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricCyan,
                            selectedLabelColor = DarkTextOnCyan
                        )
                    )
                }
            }

            // Class Filter Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedClass == null,
                    onClick = { selectedClass = null },
                    label = { Text("All Classes") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AmberGlow,
                        selectedLabelColor = DarkTextOnCyan
                    )
                )
                CarClass.entries.forEach { carClass ->
                    FilterChip(
                        selected = selectedClass == carClass,
                        onClick = { selectedClass = if (selectedClass == carClass) null else carClass },
                        label = { Text(carClass.displayName) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AmberGlow,
                            selectedLabelColor = DarkTextOnCyan
                        )
                    )
                }
            }
        }

        // Cars List
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(filteredCars, key = { it.id }) { car ->
                val ownedCount = ownedCars.count { it.carModelId == car.id && !it.rentalPass }
                val isRented = ownedCars.any { it.carModelId == car.id && it.rentalPass }
                DealershipCarCard(
                    car = car,
                    ownedCount = ownedCount,
                    isRented = isRented,
                    affordable = coreBalance >= car.priceCore,
                    onClick = { inspectingCar = car }
                )
            }
        }
    }

    inspectingCar?.let { car ->
        CarSpecsDialog(
            carSpec = car,
            ownedCar = null,
            coreBalance = coreBalance,
            isMutating = isMutating,
            hasActiveRental = hasActiveRental,
            nextRentalAllowedAtMs = nextRentalAllowedAtMs,
            onDismiss = { inspectingCar = null },
            onBuyCar = {
                onBuyCar(car)
                inspectingCar = null
            },
            onRentCar = { selectedCar, pass ->
                onRentCar(selectedCar, pass)
                inspectingCar = null
            }
        )
    }
}

@Composable
private fun DealershipCarCard(
    car: CarSpec,
    ownedCount: Int,
    isRented: Boolean,
    affordable: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MetalBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("dealership_car_${car.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniBadge(car.country.code, ElectricCyan)
                        MiniBadge(car.carClass.displayName.uppercase(), AmberGlow)
                        MiniBadge("${"%.1fx".format(car.classEarningMultiplier)} PAY", EmeraldCore)
                        if (isRented) {
                            MiniBadge("RENTED", ElectricCyan)
                        } else if (ownedCount > 0) {
                            MiniBadge("OWNED x$ownedCount", EmeraldCore)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "${car.year} ${car.brand} ${car.model}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = car.engineSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateMuted
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "§${formatCore(car.priceCore)}",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (affordable) EmeraldCore else SlateMuted,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Rent §${formatCore(car.rentalPriceCore(RentalPassOption.ONE_HOUR))}/hr",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CarbonSurfaceVariant)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                QuickStat("POWER", "${car.baseHp} HP")
                QuickStat("0–100", "${car.zeroToHundredSec}s")
                QuickStat("TOP", "${car.topSpeedKmh} km/h")
                QuickStat("DRIVE", car.drivetrain.label)
            }
        }
    }
}

@Composable
private fun MiniBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun QuickStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = SlateMuted)
        Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
    }
}
