package com.stemotion.core.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class PublicBodyLimitFilterTest {
    final PublicBodyLimitFilter filter = new PublicBodyLimitFilter(new ObjectMapper());

    /** A chunked body declares no length, so the bytes themselves are counted. */
    static MockHttpServletRequest chunked(String uri, int bytes) {
        var request = new MockHttpServletRequest("POST", uri) {
            @Override public long getContentLengthLong() { return -1; }
            @Override public int getContentLength() { return -1; }
        };
        request.setContent(new byte[bytes]);
        return request;
    }

    @Test void aChunkedBodyOverTheCapIs413() throws Exception {
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();
        filter.doFilter(chunked("/api/v1/public/workspace-applications", PublicBodyLimitFilter.MAX_BYTES + 1), response, chain);
        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(chain.getRequest()).isNull();
    }

    @Test void aBodyAtTheCapReachesTheEndpointWhole() throws Exception {
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();
        filter.doFilter(chunked("/api/v1/public/workspace-applications", PublicBodyLimitFilter.MAX_BYTES), response, chain);
        assertThat(chain.getRequest()).isNotNull();
        assertThat(chain.getRequest().getInputStream().readAllBytes()).hasSize(PublicBodyLimitFilter.MAX_BYTES);
    }

    @Test void signedInEndpointsAreLeftAlone() throws Exception {
        var request = chunked("/api/v1/scripts", PublicBodyLimitFilter.MAX_BYTES + 1);
        var chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isSameAs(request);
    }
}
