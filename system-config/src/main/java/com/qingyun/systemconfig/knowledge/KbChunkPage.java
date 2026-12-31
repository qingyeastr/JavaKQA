package com.qingyun.systemconfig.knowledge;

import java.util.List;

public record KbChunkPage(List<KbChunkView> items, long total, int page, int size) {
}
