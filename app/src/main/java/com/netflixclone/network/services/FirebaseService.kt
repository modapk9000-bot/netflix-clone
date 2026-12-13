package com.netflixclone.network.services

import com.netflixclone.network.models.FeedResponse

interface FirebaseService {
    suspend fun fetchFeedItems(page: Int): FeedResponse
}

class StubFirebaseService : FirebaseService {
    override suspend fun fetchFeedItems(page: Int): FeedResponse {
        return FeedResponse(
            page = page,
            results = emptyList(),
            totalPages = 1,
            totalResults = 0,
        )
    }
}
