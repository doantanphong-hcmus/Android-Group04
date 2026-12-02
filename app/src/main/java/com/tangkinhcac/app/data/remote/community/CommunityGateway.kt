package com.tangkinhcac.app.data.remote.community

import com.tangkinhcac.app.data.repository.CommunityRepository

/** Transport implementation uses the same domain operations, without leaking Retrofit types. */
interface CommunityGateway : CommunityRepository
