package com.example.usercrud.product;

import java.util.List;

public record CsvImportResult(int created, int updated, List<CsvImportError> errors) {
}
