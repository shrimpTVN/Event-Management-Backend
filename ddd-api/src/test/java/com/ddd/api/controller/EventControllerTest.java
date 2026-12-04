package com.ddd.api.controller;

import com.ddd.api.dto.event.res.EventRegistrationCountResponseDto;
import com.ddd.api.dto.event.res.EventResponseDto;
import com.ddd.api.exception.GlobalExceptionHandler;
import com.ddd.api.mapper.EventApiMapper;
import com.ddd.application.dto.event.EventInfoDto;
import com.ddd.application.dto.event.EventRegistrationCountDto;
import com.ddd.application.service.event.DailyEventRecommendationService;
import com.ddd.application.service.event.EventCommandService;
import com.ddd.application.service.event.EventQueryService;
import com.ddd.application.service.event.EventRegistrationCountQueryService;
import com.ddd.application.service.event.EventViewCommandService;
import com.ddd.application.service.event.StoredEventCommandService;
import com.ddd.application.service.event.StoredEventQueryService;
import com.ddd.domain.exception.BusinessException;
import com.ddd.domain.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class EventControllerTest {

    @Mock
    private EventCommandService eventCommandService;
    @Mock
    private EventQueryService eventQueryService;
    @Mock
    private StoredEventCommandService storedEventCommandService;
    @Mock
    private StoredEventQueryService storedEventQueryService;
    @Mock
    private DailyEventRecommendationService eventRecommendationService;
    @Mock
    private EventApiMapper eventApiMapper;
    @Mock
    private EventViewCommandService eventViewCommandService;
    @Mock
    private EventRegistrationCountQueryService eventRegistrationCountQueryService;

    @InjectMocks
    private EventController eventController;

    private MockMvc mockMvc() {
        return MockMvcBuilders.standaloneSetup(eventController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void getEventRegistrationCounts_returnsSingleEventQuotaSnapshot() throws Exception {
        var dto = new EventRegistrationCountDto(
                42L, 100, 50, 50, true, 85L, 50L, 35L, false, true, false, false
        );
        var responseDto = new EventRegistrationCountResponseDto(
                42L, 100, 50, 50, true, 85L, 50L, 35L, false, true, false, false
        );
        when(eventRegistrationCountQueryService.getRegistrationCount(42L)).thenReturn(dto);
        when(eventApiMapper.toRegistrationCountResponseDto(dto)).thenReturn(responseDto);

        mockMvc().perform(get("/events/42/registration-counts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Success"))
                .andExpect(jsonPath("$.data.eventId").value(42))
                .andExpect(jsonPath("$.data.registeredCount").value(85))
                .andExpect(jsonPath("$.data.maleRegisteredCount").value(50))
                .andExpect(jsonPath("$.data.femaleRegisteredCount").value(35))
                .andExpect(jsonPath("$.data.isFull").value(false))
                .andExpect(jsonPath("$.data.isMaleFull").value(true))
                .andExpect(jsonPath("$.data.isFemaleFull").value(false))
                .andExpect(jsonPath("$.data.registrationClosed").value(false));
    }

    @Test
    void getEventRegistrationCounts_whenMissingEvent_returns404() throws Exception {
        when(eventRegistrationCountQueryService.getRegistrationCount(999L))
                .thenThrow(new ResourceNotFoundException("Event not found with id: 999"));

        mockMvc().perform(get("/events/999/registration-counts"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getEventsRegistrationCounts_returnsBatchListAndHandlesValidationErrors() throws Exception {
        var dto1 = new EventRegistrationCountDto(42L, 100, 50, 50, true, 85L, 50L, 35L, false, true, false, false);
        var dto2 = new EventRegistrationCountDto(43L, 20, 0, 0, false, 20L, 12L, 8L, true, false, false, false);
        var res1 = new EventRegistrationCountResponseDto(42L, 100, 50, 50, true, 85L, 50L, 35L, false, true, false, false);
        var res2 = new EventRegistrationCountResponseDto(43L, 20, 0, 0, false, 20L, 12L, 8L, true, false, false, false);

        when(eventRegistrationCountQueryService.getRegistrationCounts(List.of(42L, 43L)))
                .thenReturn(List.of(dto1, dto2));
        when(eventApiMapper.toRegistrationCountResponseDto(dto1)).thenReturn(res1);
        when(eventApiMapper.toRegistrationCountResponseDto(dto2)).thenReturn(res2);

        mockMvc().perform(get("/events/registration-counts").param("ids", "42,43"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].eventId").value(42))
                .andExpect(jsonPath("$.data[1].isFull").value(true));

        verify(eventRegistrationCountQueryService).getRegistrationCounts(List.of(42L, 43L));
    }

    @Test
    void getEventsRegistrationCounts_whenInvalidIds_returns400() throws Exception {
        when(eventRegistrationCountQueryService.getRegistrationCounts(null))
                .thenThrow(BusinessException.withField("ids", "Event ids must not be empty"));

        mockMvc().perform(get("/events/registration-counts"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.ids").value("Event ids must not be empty"));
    }

    @Test
    void getEventById_exposesGenderCounts() throws Exception {
        Instant now = Instant.parse("2026-12-04T05:00:00Z");
        var info = new EventInfoDto(
                42L, "Event", "Desc", "Hall", now, now.plusSeconds(3600), now.plusSeconds(7200),
                100, 50, 50, "banner.png", "PUBLISHED", 1L, "Type", 2L, "Criteria",
                "Club", 3L, null, null, true, true, null, now, List.of(),
                15L, false, false, false, true, null, null, null, 9L, 6L
        );
        var res = new EventResponseDto(
                42L, "Event", "Desc", "Hall", now, now.plusSeconds(3600), now.plusSeconds(7200),
                100, 50, 50, "banner.png", "PUBLISHED", 1L, "Type", 2L, "Criteria",
                "Club", 3L, null, null, true, true, null, List.of(), now,
                15L, false, false, false, true, null, null, null, 9L, 6L
        );
        when(eventQueryService.getEventById(42L)).thenReturn(info);
        when(eventApiMapper.toResponseDto(info)).thenReturn(res);

        mockMvc().perform(get("/events/42"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.registeredCount").value(15))
                .andExpect(jsonPath("$.data.maleRegisteredCount").value(9))
                .andExpect(jsonPath("$.data.femaleRegisteredCount").value(6));
    }
}
