package com.ddd.api.controller;

import com.ddd.api.common.BaseResponse;
import com.ddd.api.dto.event.req.EventCreateRequestDto;
import com.ddd.api.dto.event.req.EventFilterRequestDto;
import com.ddd.api.dto.event.req.EventUpdateRequestDto;
import com.ddd.api.dto.event.req.EventVisibilityRequestDto;
import com.ddd.api.dto.event.req.ViewedEventsRequestDto;
import com.ddd.api.dto.event.res.EventRecommendationResponseDto;
import com.ddd.api.dto.event.res.EventRegistrationCountResponseDto;
import com.ddd.api.dto.event.res.EventResponseDto;
import com.ddd.api.dto.event.res.StoredEventStatusResponseDto;
import com.ddd.api.mapper.EventApiMapper;
import com.ddd.application.dto.event.EventCreateDto;
import com.ddd.application.dto.event.EventInfoDto;
import com.ddd.application.dto.event.EventUpdateDto;
import com.ddd.application.dto.event.StoredEventStatusDto;
import com.ddd.application.dto.recommendation.EventRecommendationDto;
import com.ddd.application.service.event.EventCommandService;
import com.ddd.application.service.event.EventQueryService;
import com.ddd.application.service.event.EventRegistrationCountQueryService;
import com.ddd.application.service.event.DailyEventRecommendationService;
import com.ddd.application.service.event.EventViewCommandService;
import com.ddd.application.service.event.StoredEventCommandService;
import com.ddd.application.service.event.StoredEventQueryService;
import com.ddd.application.utils.ServiceUtil;
import com.ddd.domain.enums.EventStatusEnum;
import com.ddd.domain.exception.UnauthorizedException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/events")
@RequiredArgsConstructor
public class EventController {
    private final EventCommandService eventCommandService;
    private final EventQueryService eventQueryService;
    private final StoredEventCommandService storedEventCommandService;
    private final StoredEventQueryService storedEventQueryService;
    private final DailyEventRecommendationService eventRecommendationService;
    private final EventApiMapper eventApiMapper;
    private final EventViewCommandService eventViewCommandService;
    private final EventRegistrationCountQueryService eventRegistrationCountQueryService;

    @GetMapping({"", "/"})
    public BaseResponse<Page<EventResponseDto>> searchEvents(
            @ModelAttribute EventFilterRequestDto request) {
        //User can only search for ACTIVE events
        EventFilterRequestDto effectiveFilter = new EventFilterRequestDto(request);

        Page<EventInfoDto> eventInfoPage = eventQueryService.searchAndFilterEvents(
                eventApiMapper.toEventSearchCriteriaDto(effectiveFilter)
        );

        return BaseResponse.of(eventInfoPage.map(eventApiMapper::toResponseDto));
    }

    @GetMapping("/admin")
    public BaseResponse<Page<EventResponseDto>> searchEventsForAdmin(
            @ModelAttribute EventFilterRequestDto request) {

        Page<EventInfoDto> eventInfoPage = eventQueryService.searchAndFilterEvents(
                eventApiMapper.toEventSearchCriteriaDto(request)
        );
        return BaseResponse.of(eventInfoPage.map(eventApiMapper::toResponseDto));
    }

    @GetMapping("/{id:[0-9]+}")
    public BaseResponse<EventResponseDto> getEventById(@PathVariable Long id) {
        EventInfoDto eventInfoDto = eventQueryService.getEventById(id);
        return BaseResponse.of(eventApiMapper.toResponseDto(eventInfoDto));
    }

    @GetMapping("/{id:[0-9]+}/registration-counts")
    public BaseResponse<EventRegistrationCountResponseDto> getEventRegistrationCounts(
            @PathVariable Long id) {
        return BaseResponse.of(eventApiMapper.toRegistrationCountResponseDto(
                eventRegistrationCountQueryService.getRegistrationCount(id)
        ));
    }

    @GetMapping("/registration-counts")
    public BaseResponse<List<EventRegistrationCountResponseDto>> getEventsRegistrationCounts(
            @RequestParam(required = false) List<Long> ids) {
        List<EventRegistrationCountResponseDto> counts = eventRegistrationCountQueryService.getRegistrationCounts(ids)
                .stream()
                .map(eventApiMapper::toRegistrationCountResponseDto)
                .toList();
        return BaseResponse.of(counts);
    }

    @GetMapping("/fanpage/{fanpageId}")
    public BaseResponse<Page<EventResponseDto>> getAllEventInfoByFanpageId(
            @PathVariable Long fanpageId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        
        Page<EventInfoDto> eventInfoPage = eventQueryService.getAllEventsByFanpageId(fanpageId, page, size, sortBy, sortDir);
        return BaseResponse.of(eventInfoPage.map(eventApiMapper::toResponseDto));
    }

    @GetMapping("/{eventId}/is-stored")
    public BaseResponse<StoredEventStatusResponseDto> isEventStored(
            @PathVariable Long eventId,
            Authentication authentication) {
        String email = authentication.getName();
        StoredEventStatusDto dto = storedEventQueryService.isEventStored(eventId, email);
        return BaseResponse.of(eventApiMapper.toStoredStatusResponseDto(dto));
    }

    @GetMapping({"/me/stored", "/stored"})
    public BaseResponse<Page<EventResponseDto>> getStoredEvents(
            Authentication authentication,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        if (authentication == null || authentication.getName() == null) {
            throw new UnauthorizedException("Authentication required");
        }
        String email = authentication.getName();
        Pageable pageable = ServiceUtil.createPageable(page, size, sortBy, sortDir);
        Page<EventInfoDto> storedEvents = storedEventQueryService.getStoredEvents(email, pageable);
        return BaseResponse.of(storedEvents.map(eventApiMapper::toResponseDto));
    }

    @GetMapping("/recommendations")
    public BaseResponse<Page<EventRecommendationResponseDto>> getRecommendations(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<EventRecommendationDto> recommendations = eventRecommendationService.getRecommendations(pageable);
        return BaseResponse.of(recommendations.map(eventApiMapper::toRecommendationResponseDto));
    }

    @PostMapping("/fanpage-member")
    public BaseResponse<Long> createEvent(
            @Valid @RequestBody EventCreateRequestDto eventCreateRequestDto) {
        EventCreateDto createDto = eventApiMapper.toCreateDto(eventCreateRequestDto);
        Long eventId = eventCommandService.createEvent(createDto);
        return BaseResponse.of(eventId);
    }

    @PutMapping({"/fanpage-member/{id}"})
    public BaseResponse<Void> updateEvent(
            @PathVariable Long id,
            @Valid @RequestBody EventUpdateRequestDto eventUpdateRequestDto,
            Authentication authentication) {
        String email = authentication.getName();
        EventUpdateDto updateDto = eventApiMapper.toUpdateDto(eventUpdateRequestDto);
        eventCommandService.updateEvent(id, updateDto, email);
        return BaseResponse.ok();
    }

    @PatchMapping({"/fanpage-member/{id}/status"})
    public BaseResponse<Void> changeEventStatus(
            @PathVariable Long id,
            @RequestParam EventStatusEnum status,
            Authentication authentication) {
        String email = authentication.getName();
        eventCommandService.changeEventStatus(id, status, email);
        return BaseResponse.ok();
    }

    @DeleteMapping({"/admin/{id}", "/fanpage-member/{id}"})
    public BaseResponse<Void> deleteEvent(
            @PathVariable Long id,
            Authentication authentication) {
        String email = authentication.getName();
        eventCommandService.deleteEvent(id, email);
        return BaseResponse.ok();
    }

    @PatchMapping("/admin/{id}/visibility")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    public BaseResponse<Void> updateEventVisibilityByAdmin(
            @PathVariable Long id,
            @Valid @RequestBody EventVisibilityRequestDto request) {
        eventCommandService.updateEventVisibilityByAdmin(id, request.hidden(), request.reason());
        return BaseResponse.ok();
    }

    @PostMapping("/{eventId}/store")
    public BaseResponse<Void> storeEvent(
            @PathVariable Long eventId,
            Authentication authentication) {
        String email = authentication.getName();
        storedEventCommandService.storeEvent(eventId, email);
        return BaseResponse.ok();
    }

    @DeleteMapping("/{eventId}/store")
    public BaseResponse<Void> unstoreEvent(
            @PathVariable Long eventId,
            Authentication authentication) {
        String email = authentication.getName();
        storedEventCommandService.unstoreEvent(eventId, email);
        return BaseResponse.ok();
    }

    @PostMapping("/views")
    public BaseResponse<Void> recordViews(@Valid @RequestBody ViewedEventsRequestDto request) {
        eventViewCommandService.recordViews(eventApiMapper.toViewedEventsDto(request));
        return BaseResponse.ok();
    }


}

