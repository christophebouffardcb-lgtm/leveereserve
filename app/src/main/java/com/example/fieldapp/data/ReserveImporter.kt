package com.example.fieldapp.data

import com.example.fieldapp.drive.DriveUploader
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import java.io.ByteArrayInputStream

class ReserveImporter(
    private val drive: DriveUploader,
    private val repository: DeviceRepository
) {

    suspend fun importDepuisDepot(): Int {
        val fichiers = drive.listDepotFiles().filter {
            it.name.endsWith(".csv", ignoreCase = true) || it.name.endsWith(".xlsx", ignoreCase = true)
        }
        var total = 0
        for (fichier in fichiers) {
            val bytes = drive.downloadFile(fichier.id)
            val appareils = if (fichier.name.endsWith(".csv", ignoreCase = true)) {
                parseCsv(bytes)
            } else {
                parseXlsx(bytes)
            }
            appareils.forEach { repository.upsert(it) }
            total += appareils.size
        }
        return total
    }

    private fun parseCsv(bytes: ByteArray): List<Appareil> {
        val texte = bytes.toString(Charsets.UTF_8).removePrefix("﻿")
        val lignes = texte.lines().filter { it.isNotBlank() }
        if (lignes.isEmpty()) return emptyList()
        val separateur = if (lignes.first().contains(";")) ";" else ","
        val header = lignes.first().split(separateur).map { it.trim().lowercase() }
        val hasHeader = header.any { it.contains("nom") || it.contains("adresse") }
        val data = if (hasHeader) lignes.drop(1) else lignes
        return data.mapNotNull { ligne -> ligne.split(separateur).map { it.trim() }.toAppareil() }
    }

    private fun parseXlsx(bytes: ByteArray): List<Appareil> {
        XSSFWorkbook(ByteArrayInputStream(bytes)).use { wb ->
            val sheet = wb.getSheetAt(0)
            val result = mutableListOf<Appareil>()
            val headerRow = sheet.getRow(0)
            val hasHeader = headerRow?.any { cell ->
                val v = cellValue(cell).lowercase()
                v.contains("nom") || v.contains("adresse")
            } ?: false
            val start = if (hasHeader) 1 else 0
            for (i in start..sheet.lastRowNum) {
                val row = sheet.getRow(i) ?: continue
                val valeurs = (0 until (row.lastCellNum.coerceAtLeast(1))).map { col -> cellValue(row.getCell(col)) }
                result.add(valeurs.toAppareil())
            }
            return result
        }
    }

    private fun cellValue(cell: org.apache.poi.ss.usermodel.Cell?): String {
        if (cell == null) return ""
        return when (cell.cellType) {
            CellType.NUMERIC -> {
                val v = cell.numericCellValue
                if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
            }
            CellType.STRING -> cell.stringCellValue.trim()
            CellType.BOOLEAN -> cell.booleanCellValue.toString()
            else -> ""
        }
    }

    private fun List<String>.toAppareil(): Appareil {
        fun get(i: Int) = if (i < size) this[i] else ""
        return Appareil(
            nom = get(0),
            adresse = get(1),
            latitude = get(2).replace(",", ".").toDoubleOrNull() ?: 0.0,
            longitude = get(3).replace(",", ".").toDoubleOrNull() ?: 0.0,
            statut = get(4).ifBlank { "A_FAIRE" },
            technicien = get(5),
            indexCompteur = get(6),
            dateLeve = get(7),
            commentaire = get(8)
        )
    }
}
