package com.businessplatform.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.businessplatform.inventory.domain.InventoryModels.StockUnit;
import org.junit.jupiter.api.Test;

class ProductImportTests {

    @Test
    void readsTheSheetAsExcelInSpanishSavesIt() {
        var parsed = ProductImport.parse("""
                ﻿Nombre;Marca;Línea;Unidad;Precio;Código de barras;Stock inicial;Costo unitario;Stock mínimo
                Leche Gloria azul;Gloria;Lácteos;und;4,50;7751271000123;24;3,20;6
                "Arroz; extra";Costeño;;kg;1.250,50;;10,5;;
                """);

        assertThat(parsed.problems()).isEmpty();
        var milk = parsed.rows().getFirst();
        assertThat(milk.line()).isEqualTo(2);
        assertThat(milk.priceCents()).isEqualTo(450);
        assertThat(milk.openingStock()).isEqualTo(24_000);
        assertThat(milk.unitCostCents()).isEqualTo(320);
        assertThat(milk.minimumStock()).isEqualTo(6_000);
        assertThat(milk.barcode()).isEqualTo("7751271000123");
        var rice = parsed.rows().get(1);
        assertThat(rice.name()).isEqualTo("Arroz; extra");
        assertThat(rice.unit()).isEqualTo(StockUnit.KILOGRAM);
        assertThat(rice.priceCents()).isEqualTo(125_050);
        assertThat(rice.openingStock()).isEqualTo(10_500);
        assertThat(rice.lineName()).isNull();
        assertThat(rice.unitCostCents()).isNull();
    }

    @Test
    void readsCommasAndTitlesWithoutAccents() {
        var parsed = ProductImport.parse("nombre,precio,unidad\r\nPan frances,S/ 0.30,\r\n\r\nGaseosa,\"1,250.00\",UND\r\n");

        assertThat(parsed.problems()).isEmpty();
        assertThat(parsed.rows()).extracting(ProductImport.Row::priceCents).containsExactly(30L, 125_000L);
        assertThat(parsed.rows()).extracting(ProductImport.Row::unit).containsOnly(StockUnit.UNIT);
    }

    @Test
    void explainsEachWrongRowAndKeepsTheGoodOnes() {
        var parsed = ProductImport.parse("""
                Nombre;Precio;Unidad;Stock inicial
                ;5
                Galletas;;und
                Azúcar;4;bolsa
                Huevos;0,40;und;2,5
                Atún;6;und;12
                Agua;abc
                """);

        assertThat(parsed.rows()).extracting(ProductImport.Row::name).containsExactly("Atún");
        assertThat(parsed.problems()).extracting(ProductImport.Problem::line).containsExactly(2, 3, 4, 5, 7);
        assertThat(parsed.problems().get(2).message()).contains("bolsa");
        assertThat(parsed.problems().get(3).message()).contains("sin decimales");
    }

    @Test
    void needsTheTitlesAndSomethingBelowThem() {
        assertThat(ProductImport.parse("").problems()).hasSize(1);
        assertThat(ProductImport.parse("Producto;Valor\nLeche;4").problems().getFirst().message()).contains("Nombre y Precio");
        assertThat(ProductImport.parse("Nombre;Precio\n\n").problems().getFirst().message()).contains("no tiene productos");
    }

    @Test
    void stopsAtTheLimitOfRows() {
        var sheet = new StringBuilder("Nombre;Precio\n");
        for (var index = 0; index < ProductImport.MAX_ROWS + 5; index += 1) {
            sheet.append("Producto ").append(index).append(";1\n");
        }
        var parsed = ProductImport.parse(sheet.toString());

        assertThat(parsed.rows()).hasSize(ProductImport.MAX_ROWS);
        assertThat(parsed.problems()).singleElement().extracting(ProductImport.Problem::message).asString().contains("más de 2 000");
    }
}
