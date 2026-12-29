package io.github.hooh24.tobira.pdf;

import android.os.ParcelFileDescriptor;
import io.github.hooh24.tobira.pdf.IPdfDocument;

interface IPdfRenderService {
    /** Null if the file cannot be opened; status[0] then says why (PdfRenderService.STATUS_*). */
    IPdfDocument open(in ParcelFileDescriptor file, out int[] status);
}
