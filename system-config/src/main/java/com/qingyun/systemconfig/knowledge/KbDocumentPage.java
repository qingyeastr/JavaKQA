package com.qingyun.systemconfig.knowledge;

import java.util.List;

public record KbDocumentPage(List<KbDocumentView> items, long total, int page, int size) {
}
