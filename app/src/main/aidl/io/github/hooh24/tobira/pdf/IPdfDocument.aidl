package io.github.hooh24.tobira.pdf;

import android.graphics.Bitmap;

/** One opened PDF in the isolated process (#116). */
interface IPdfDocument {
    int pageCount();

    /** Width and height of each page in points, in turn; 0 for a page that cannot be read. */
    int[] pageSizes(int first, int count);

    /**
     * The area at (left, top) of size width x height, of a page scaled to pageWidth x pageHeight
     * pixels. Null if the page cannot be drawn.
     */
    Bitmap render(int page, int pageWidth, int pageHeight, int left, int top, int width, int height);

    oneway void close();
}
