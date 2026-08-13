package com.marina.labs.model.dto.summary;

import com.marina.labs.model.enums.DocumentProfile;
import com.marina.labs.model.enums.InvoiceType;
import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocumentTypeSummary {
    private DocumentProfile documentProfile;
    private InvoiceType invoiceType;
    private String resourceFolder;
}