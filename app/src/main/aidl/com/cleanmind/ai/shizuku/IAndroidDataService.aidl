package com.cleanmind.ai.shizuku;

interface IAndroidDataService {
    void destroy() = 16777114;

    String scanAndroidData(String rootDir) = 1;

    String listDirectory(String dirPath) = 2;

    long deletePath(String targetPath) = 3;

    String trimAllAppCaches() = 4;

    String getDiskStatsAppRanking() = 5;
}
