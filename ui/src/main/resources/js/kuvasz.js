const THEME_CHANGE_EVENT = 'kuvasz:theme-change';

// Dark/light mode toggle
const setTheme = (theme) => {
    document.documentElement.setAttribute('data-bs-theme', theme);
    localStorage.setItem('kuvasz-theme', theme);
    window.dispatchEvent(new Event(THEME_CHANGE_EVENT));
};

// Gray palette ('base') and accent color ('primary') of tabler-themes.css, applied eagerly on the next page loads
const setThemeOption = (option, value) => {
    document.documentElement.setAttribute(`data-bs-theme-${option}`, value);
    localStorage.setItem(`kuvasz-theme-${option}`, value);
};

// The appearance card of the Settings page, preselecting what's applied at the moment
const appearanceSettings = (defaultPrimary) => ({
    base: document.documentElement.getAttribute('data-bs-theme-base'),
    primary: document.documentElement.getAttribute('data-bs-theme-primary') || defaultPrimary,
});

// Auto-select the active route in the navigation
document.addEventListener('DOMContentLoaded', function () {
    const navLinks = document.querySelectorAll('.nav-link');
    const currentPath = window.location.pathname;

    navLinks.forEach(link => {
        let linkPath = link.getAttribute('href');
        if (linkPath === "") {
            linkPath = '/';
        }
        if (currentPath === linkPath
            || (currentPath.startsWith(linkPath) && linkPath !== "/")
            || (
                (currentPath.startsWith('/http-monitors')
                    || currentPath.startsWith('/push-monitors')
                    || currentPath.startsWith('/icmp-monitors')
                    || currentPath.startsWith('/tcp-monitors')
                    || currentPath.startsWith('/dns-monitors')
                ) && linkPath === '#navbar-monitors')
        ) {
            link.parentNode.classList.add('active');
        }
    });
});

// Sends an HTMX event to the target element
const sendHtmxEvent = (target, eventName) => {
    htmx.trigger(target, eventName);
};

// Sends a custom window event
const sendWindowEvent = (eventName) => {
    const event = new CustomEvent(eventName);
    window.dispatchEvent(event);
};

// Initializes the Bootstrap tooltips that HTMX swapped in
const reInitTooltips = () => {
    // The tooltips of the elements that were swapped out would burn in, as nothing would ever hide them anymore
    document.querySelectorAll('div.tooltip').forEach(tooltip => {
        if (!document.querySelector(`[aria-describedby="${tooltip.id}"]`)) {
            tooltip.remove();
        }
    });

    document.querySelectorAll('[data-bs-toggle="tooltip"]').forEach(tooltipTriggerEl => {
        // The existing ones are left alone, see disposeComponents()
        if (tabler.Tooltip.getInstance(tooltipTriggerEl)) {
            return;
        }
        new tabler.Tooltip(tooltipTriggerEl, {
            delay: {show: 50, hide: 50},
            html: tooltipTriggerEl.getAttribute("data-bs-html") === "true",
            placement: tooltipTriggerEl.getAttribute('data-bs-placement') ?? 'auto'
        });
    });
};

// Renders the Tabler sparklines that were swapped in by HTMX after the page load
const initSparklines = () => {
    document.querySelectorAll('[data-bs-toggle="sparkline"]')
        .forEach(sparkline => tabler.Sparkline.getOrCreateInstance(sparkline));
};

// Longer than the show/hide delay and the fade transition of the tooltips together
const TOOLTIP_DISPOSE_DELAY_MS = 1000;

// Disposes the tooltips and sparklines of the containers HTMX is about to swap out, otherwise their instances would
// keep the detached elements in memory
const disposeComponents = (...containers) => {
    const tooltips = [];
    containers.filter(Boolean).forEach(container => {
        container.querySelectorAll('[data-bs-toggle="sparkline"]')
            .forEach(sparkline => tabler.Sparkline.getInstance(sparkline)?.dispose());
        container.querySelectorAll('[data-bs-toggle="tooltip"]').forEach(tooltipTriggerEl => {
            const tooltip = tabler.Tooltip.getInstance(tooltipTriggerEl);
            if (tooltip) {
                tooltips.push(tooltip);
            }
        });
    });
    // Disposing a tooltip while it fades in or out would make the pending callback of its transition fail on the
    // already disposed instance, so they are only disposed once they are surely over
    setTimeout(() => tooltips.forEach(tooltip => tooltip.dispose()), TOOLTIP_DISPOSE_DELAY_MS);
};

// Sanitizes text input by trimming whitespace and converting empty strings to null
const sanitizeTextInput = (inputValue) => {
    if (typeof inputValue !== 'string') {
        return null;
    }
    if (inputValue.trim() === '') {
        return null;
    }
    return inputValue;
};

// Splits a string by a delimiter and return the parts over the limit as the last element, as they were in the
// original string
const splitWithLimit = (str, delimiter, limit) => {
    const parts = str.split(delimiter);
    if (parts.length <= limit) {
        return parts;
    }
    const limitedParts = parts.slice(0, limit - 1);
    limitedParts.push(parts.slice(limit - 1).join(delimiter));
    return limitedParts;
};

// Maps HTTP status codes to badge CSS classes
const statusCodeToBadgeClass = (statusCode) => {
    return statusCode.substring(0, 1) === '1' ? 'status-azure' :
        statusCode.substring(0, 1) === '2' ? 'status-green' :
            statusCode.substring(0, 1) === '3' ? 'status-yellow' :
                statusCode.substring(0, 1) === '4' ? 'status-red' : '';
};

const HTML_ESCAPES = {'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'};

// Escapes the HTML special characters of a text that is interpolated into a markup string
const escapeHtml = (text) => String(text ?? '').replace(/[&<>"']/g, (char) => HTML_ESCAPES[char]);

// Builds the markup of a toast. Its header and body can carry remote content (e.g. the error of an integration
// test request), so both of them have to be escaped
const buildToastMarkup = (header, content, statusClass, autoHide) =>
    `<div class="toast fade" role="alert" aria-live="assertive" aria-atomic="true" data-bs-autohide="${autoHide}" ${autoHide ? 'data-bs-delay="3000"' : ''}>
            <div class="toast-header">
                <span class="status-dot ${statusClass} me-2"></span>
                <strong class="me-auto">${escapeHtml(header)}</strong>
                <button type="button" class="ms-2 btn-close" data-bs-dismiss="toast" aria-label="Close"></button>
            </div>
            <div class="toast-body">${escapeHtml(content)}</div>
        </div>`.trim();

// Shows a toast notification using Tabler's toast component
const showToast = (header, content, statusClass, autoHide) => {
    const html = buildToastMarkup(header, content, statusClass, autoHide);
    const toastElement = document.createElement('template');
    toastElement.innerHTML = html;
    const toastContainer = document.querySelector("#toast-container");
    toastContainer.appendChild(toastElement.content.firstChild);
    new tabler.Toast(toastContainer.lastElementChild).show();
};

// Generates a random UUIDv4. Prefers crypto.randomUUID, but that is only exposed in secure contexts (HTTPS or
// localhost), so we fall back to crypto.getRandomValues - which is always available - for plain-HTTP deployments.
const createRandomSecret = () => {
    if (typeof crypto.randomUUID === 'function') {
        return crypto.randomUUID();
    }
    const bytes = crypto.getRandomValues(new Uint8Array(16));
    bytes[6] = (bytes[6] & 0x0f) | 0x40;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    const hex = [...bytes].map(b => b.toString(16).padStart(2, '0'));
    return `${hex.slice(0, 4).join('')}-${hex.slice(4, 6).join('')}-${hex.slice(6, 8).join('')}-` +
        `${hex.slice(8, 10).join('')}-${hex.slice(10, 16).join('')}`;
};

const copyToClipboard = async (text, trigger) => {
    if (navigator.clipboard) {
        await navigator.clipboard.writeText(text);
        return;
    }
    const textArea = document.createElement('textarea');
    textArea.value = text;
    textArea.readOnly = true;
    textArea.style.position = 'fixed';
    textArea.style.opacity = '0';
    trigger.parentElement.appendChild(textArea);
    try {
        textArea.select();
        if (!document.execCommand('copy')) {
            throw new Error('The browser refused to copy the text');
        }
    } finally {
        textArea.remove();
        trigger.focus();
    }
};

// --------- API layer ---------
const jsonContentHeaders = {'Content-Type': 'application/json'};

// Generic JSON request wrapper with shared success/error handling used by every entity's CRUD calls
const apiRequest = (
    method,
    url,
    {body = null, beforeRequest = () => {}, onSuccess = () => {}, onError = () => {}, errorMessage} = {}
) => {
    beforeRequest();
    const init = {method, headers: jsonContentHeaders};
    if (body != null) {
        init.body = JSON.stringify(body);
    }
    return fetch(url, init).then(response => {
        if (response.ok) {
            return onSuccess(response);
        } else {
            onError();
            console.error(errorMessage, response.statusText);
            alert(errorMessage);
        }
    }).catch(error => {
        onError();
        console.error(errorMessage, error);
        alert(errorMessage);
    });
};

// Builds the GET/PATCH/DELETE helpers for a given entity, keeping the URL and user-facing labels in one place
const crudRequests = (basePath, entityLabel) => ({
    get: (id, beforeRequest, onSuccess, onError) => apiRequest('GET', `${basePath}/${id}`, {
        beforeRequest, onSuccess, onError,
        errorMessage: `An error occurred while loading the ${entityLabel}.`,
    }),
    patch: (id, body, beforeRequest, onSuccess, onError) => apiRequest('PATCH', `${basePath}/${id}`, {
        body, beforeRequest, onSuccess, onError,
        errorMessage: `An error occurred while toggling the ${entityLabel}.`,
    }),
    remove: (id, beforeRequest, onSuccess, onError) => apiRequest('DELETE', `${basePath}/${id}`, {
        beforeRequest, onSuccess, onError,
        errorMessage: `An error occurred while deleting the ${entityLabel}.`,
    }),
});

const httpMonitorApi = crudRequests('/api/v2/http-monitors', 'monitor');
const pushMonitorApi = crudRequests('/api/v2/push-monitors', 'monitor');
const icmpMonitorApi = crudRequests('/api/v2/icmp-monitors', 'monitor');
const tcpMonitorApi = crudRequests('/api/v2/tcp-monitors', 'monitor');
const dnsMonitorApi = crudRequests('/api/v2/dns-monitors', 'monitor');
const dockerMonitorApi = crudRequests('/api/v2/docker-monitors', 'monitor');
const statusPageApi = crudRequests('/api/v2/status-pages', 'status page');
const maintenanceWindowApi = crudRequests('/api/v2/maintenance-windows', 'maintenance window');
const incidentNoteApi = crudRequests('/api/v2/incidents/notes', 'incident note');

// --------- HTMX refresh triggers ---------
// Refreshes a monitor detail page's dynamic status blocks by triggering an HTMX event (OOB swap)
const refreshHttpMonitorDetailStatus = () => sendHtmxEvent('#http-monitor-detail-heading', 'refresh-monitor-detail-status');
const refreshPushMonitorDetailStatus = () => sendHtmxEvent('#push-monitor-detail-heading', 'refresh-monitor-detail-status');
const refreshIcmpMonitorDetailStatus = () => sendHtmxEvent('#icmp-monitor-detail-heading', 'refresh-monitor-detail-status');
const refreshTcpMonitorDetailStatus = () => sendHtmxEvent('#tcp-monitor-detail-heading', 'refresh-monitor-detail-status');
const refreshDnsMonitorDetailStatus = () => sendHtmxEvent('#dns-monitor-detail-heading', 'refresh-monitor-detail-status');
const refreshDockerMonitorDetailStatus = () => sendHtmxEvent('#docker-monitor-detail-heading', 'refresh-monitor-detail-status');

// Refreshes a monitor list by triggering an HTMX event
const refreshHttpMonitorList = () => sendHtmxEvent('#http-monitors-list', 'refresh-monitor-list');
const refreshPushMonitorList = () => sendHtmxEvent('#push-monitors-list', 'refresh-monitor-list');
const refreshIcmpMonitorList = () => sendHtmxEvent('#icmp-monitors-list', 'refresh-monitor-list');
const refreshTcpMonitorList = () => sendHtmxEvent('#tcp-monitors-list', 'refresh-monitor-list');
const refreshDnsMonitorList = () => sendHtmxEvent('#dns-monitors-list', 'refresh-monitor-list');
const refreshDockerMonitorList = () => sendHtmxEvent('#docker-monitors-list', 'refresh-monitor-list');

// Refreshes the status page list by triggering an HTMX event
const refreshStatusPageList = () => sendHtmxEvent('#status-page-list', 'refresh-status-page-list');

const refreshIncidentList = () => sendHtmxEvent('#incident-list', 'refresh-incident-list');

// Refreshes the dashboard by triggering an HTMX event
const refreshDashboard = () => sendHtmxEvent('#dashboard-overview', 'refresh-dashboard');

// --------- Paged lists ---------

// Makes the list of a listQuery load again with the current state, see PagedList.kt
const LIST_QUERY_CHANGE_EVENT = 'list-query-change';

// The parameters that the sort headers, the pages and the page sizes change, while the filters are kept
const LIST_NAVIGATION_PARAMS = ['page', 'size', 'sortedBy', 'sortOrder'];

// The query string of the given states of a list: a null value is no parameter at all, and an array is a parameter
// repeated for each of its items
const buildListQueryString = (...states) => {
    const params = new URLSearchParams();
    states.forEach(state => Object.entries(state).forEach(([name, value]) => {
        if (value === null || value === undefined) return;
        (Array.isArray(value) ? value : [value]).forEach(item => params.append(name, item));
    }));
    return params.toString();
};

/**
 * The state of a paged list: its filters, and how it's navigated (its page, page size and sorting), both by the names of
 * their query parameters. Every request of the list (the periodic refreshes too) is made with the current state, see
 * configureRequest(), and the server answers with the URL of the list page with the same state, so the address bar is
 * always a permalink.
 *
 * The navigation values are the ones of the URL of the list page, null where it leaves out the default, so the sort
 * headers and the pages simply hand over the ones of their links, see followLink().
 */
const listQuery = ({filters, emptyFilters, navigation}) => ({
    filters,
    navigation,

    init() {
        // A change of the filters starts the list over from its first page
        this.$watch('filters', () => {
            this.navigation.page = null;
            this.reload();
        });
    },

    reload() {
        htmx.trigger(this.$refs.list, LIST_QUERY_CHANGE_EVENT);
    },

    // Called on the htmx:configRequest event of the list
    configureRequest(event) {
        const path = event.detail.path.split('?')[0];
        const query = buildListQueryString(this.filters, this.navigation);
        event.detail.path = query ? `${path}?${query}` : path;
    },

    // A plain click on a sort header or a page loads the list in place, any other one (e.g. to open the link in a new
    // tab) is left to the browser
    followLink(event) {
        if (event.button !== 0 || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return;
        event.preventDefault();
        const params = new URL(event.currentTarget.href).searchParams;
        LIST_NAVIGATION_PARAMS.forEach(name => this.navigation[name] = params.get(name));
        this.reload();
    },

    setSize(size) {
        this.navigation.size = size;
        this.navigation.page = null;
        this.reload();
    },

    clearFilters() {
        this.filters = structuredClone(emptyFilters);
    },

    // Called after every swap of the list: the server shows the last page instead of one past the end, e.g. after the
    // last items of the last page were deleted
    syncFromList(list) {
        const page = list.querySelector('[data-list-page]')?.dataset.listPage;
        if (page) {
            this.navigation.page = page;
        }
    },
});

// The filters of a list from the period, or the range, of the metrics block it's nested into, see metricsBlock
const historyFiltersOf = (query) => ({period: query.period ?? null, from: query.from ?? null, to: query.to ?? null});

/*
 The heartbeats of a push monitor below the chart of their history: a paged list nested into the metrics block of the
 chart, so it always shows the same period (or range) as the chart, starting over from its first page when it changes.
 Only the type is a filter of its own. It follows the auto-refresh of the chart too, see METRICS_AUTO_REFRESHED_EVENT.
*/
const pushHeartbeatList = (state) => {
    const list = listQuery(state);
    return {
        ...list,

        init() {
            list.init.call(this);
            this.$watch('query', (query) => {
                this.filters = {...this.filters, ...historyFiltersOf(query)};
            });
        },
    };
};

/*
 The period of a paged list, or a custom range instead of it, in the filter panel of the list (see PeriodOrRange in
 ListQuery.kt), nested into its listQuery. The two rangePickers edit the rangeDraft, which is applied to the filters once
 it's valid, replacing the period, while a picked period clears the range. Only a complete, valid range ever reaches the
 filters, so the list is loaded once, not at every change of the pickers.
*/
const periodRangeFilter = ({periodParam, fromParam, toParam, defaultPeriod}) => ({
    ...rangeDraft(),

    init() {
        this.resetRangeDraft(this.appliedRange());
        // The range is cleared from outside too, e.g. by clearing every filter, which empties the pickers, even if
        // they only hold an incomplete range
        this.$watch(() => [this.filters[fromParam], this.filters[toParam]], ([from, to]) => {
            if (!from && !to) this.resetRangeDraft();
        });
    },

    appliedRange() {
        return {from: this.filters[fromParam] ?? null, to: this.filters[toParam] ?? null};
    },

    // The custom option (an empty value) while a range is applied
    periodSelectValue() {
        const {from, to} = this.appliedRange();
        return from && to ? '' : (this.filters[periodParam] ?? defaultPeriod);
    },

    // The default period leaves the parameter out
    selectPeriod(value) {
        if (!value) return;
        this.resetRangeDraft();
        this.filters = {
            ...this.filters,
            [periodParam]: value === defaultPeriod ? null : value,
            [fromParam]: null,
            [toParam]: null,
        };
    },

    // Called once the picked range is valid, see rangeDraft
    applyRangeDraft() {
        const {from, to} = this.rangeDraft;
        const end = inclusiveRangeEnd(to);
        const applied = this.appliedRange();
        if (from === applied.from && (to === applied.to || end === applied.to)) return;
        this.filters = {...this.filters, [periodParam]: null, [fromParam]: from, [toParam]: end};
    },
});

// --------- Alpine.js x-data ---------

/*
 The delete modal of a page, rendered once, and filled from the delete button that opens it (see deleteModalOpener in
 Kotlin): one of the rows of a list page, or the one of a details page. The component of that button (the row, or the
 header of the details page) is marked as loading while the item is being deleted, and onDeleted is called once it's
 deleted.
*/
const deleteModal = (api, onDeleted) => ({
    itemId: null,
    question: '',
    isDeleteDisabled: false,
    opener: null,

    fillFrom(deleteButton) {
        this.itemId = deleteButton.dataset.deleteId;
        this.question = deleteButton.dataset.deleteQuestion;
        this.isDeleteDisabled = deleteButton.dataset.deleteDisabled === 'true';
        this.opener = Alpine.$data(deleteButton);
    },

    deleteItem() {
        const opener = this.opener;
        return api.remove(
            this.itemId,
            () => opener.isRequestLoading = true,
            () => onDeleted(),
            () => opener.isRequestLoading = false
        );
    },
});

// What the delete modal of a details page does once the item is deleted: it leaves the page of the deleted item
const redirectTo = (path) => () => window.location.href = path;

// Shared list-row component for every monitor type; only the API binding and list refresh differ
const monitorListItem = (api, refreshList) => (
    monitorId,
    isMonitorEnabled,
    assignedToStatusPage,
    clonedName,
    editTitle,
    isNameLocked
) => ({
    monitorId,
    isMonitorEnabled,
    assignedToStatusPage,
    clonedName,
    editTitle,
    isNameLocked,
    isRequestLoading: false,
    cloneMonitor() {
        this.$dispatch('clone-monitor', {id: this.monitorId, name: this.clonedName});
    },
    editMonitor() {
        this.$dispatch('edit-monitor', {id: this.monitorId, title: this.editTitle, nameLocked: this.isNameLocked});
    },
    toggleMonitor() {
        api.patch(
            this.monitorId,
            {enabled: !this.isMonitorEnabled},
            () => this.isRequestLoading = true,
            () => refreshList(),
            () => this.isRequestLoading = false
        );
    }
});

const httpMonitorListItem = monitorListItem(httpMonitorApi, refreshHttpMonitorList);
const icmpMonitorListItem = monitorListItem(icmpMonitorApi, refreshIcmpMonitorList);
const tcpMonitorListItem = monitorListItem(tcpMonitorApi, refreshTcpMonitorList);
const dnsMonitorListItem = monitorListItem(dnsMonitorApi, refreshDnsMonitorList);
const dockerMonitorListItem = monitorListItem(dockerMonitorApi, refreshDockerMonitorList);
const pushMonitorListItem = monitorListItem(pushMonitorApi, refreshPushMonitorList);

const statusPageListItem = (statusPageId, isStatusPagePublic, clonedFields, editTitle) => ({
    statusPageId,
    isStatusPagePublic,
    clonedFields,
    editTitle,
    isRequestLoading: false,
    cloneStatusPage() {
        this.$dispatch('clone-status-page', {id: this.statusPageId, fields: this.clonedFields});
    },
    editStatusPage() {
        this.$dispatch('edit-status-page', {id: this.statusPageId, title: this.editTitle});
    },
    toggleStatusPageVisibility() {
        statusPageApi.patch(
            this.statusPageId,
            {public: !this.isStatusPagePublic},
            () => this.isRequestLoading = true,
            () => refreshStatusPageList(),
            () => this.isRequestLoading = false
        );
    }
});

// Shared detail-page component for every monitor type; the API binding and the status refresh differ
const monitorDetails = (api, refreshDetailStatus) => (monitorId, isMonitorEnabled) => ({
    monitorId,
    isMonitorEnabled,
    isRequestLoading: false,

    toggleMonitor() {
        api.patch(
            this.monitorId,
            {enabled: !this.isMonitorEnabled},
            () => this.isRequestLoading = true,
            () => {
                this.isRequestLoading = false;
                this.isMonitorEnabled = !this.isMonitorEnabled;
                this.$dispatch(this.isMonitorEnabled ? 'monitor-enabled' : 'monitor-disabled');
                refreshDetailStatus();
            },
            () => this.isRequestLoading = false
        );
    },
});

const httpMonitorDetails = monitorDetails(httpMonitorApi, refreshHttpMonitorDetailStatus);
const pushMonitorDetails = monitorDetails(pushMonitorApi, refreshPushMonitorDetailStatus);
const icmpMonitorDetails = monitorDetails(icmpMonitorApi, refreshIcmpMonitorDetailStatus);
const tcpMonitorDetails = monitorDetails(tcpMonitorApi, refreshTcpMonitorDetailStatus);
const dnsMonitorDetails = monitorDetails(dnsMonitorApi, refreshDnsMonitorDetailStatus);
const dockerMonitorDetails = monitorDetails(dockerMonitorApi, refreshDockerMonitorDetailStatus);

const statusPageDetails = (statusPageId, isStatusPagePublic) => ({
    statusPageId,
    isStatusPagePublic,
    isRequestLoading: false,

    toggleStatusPageVisibility() {
        statusPageApi.patch(
            this.statusPageId,
            {public: !this.isStatusPagePublic},
            () => this.isRequestLoading = true,
            () => window.location.reload(),
            () => this.isRequestLoading = false
        );
    },
});

// Formats the red, green and blue channels (0-255) as a hex color, or as rgba() when it's translucent
const toRgbColor = ([red, green, blue], opacity = 1) => {
    if (opacity < 1) return `rgba(${red}, ${green}, ${blue}, ${opacity})`;
    return '#' + [red, green, blue].map((channel) => channel.toString(16).padStart(2, '0')).join('');
};

let themeColorContext = null;

// Tabler defines its palette with oklch(), which ApexCharts can't parse, so the theme color is painted on a canvas
// and read back as plain sRGB channels
const themeColor = (name, opacity = 1) => {
    const value = getComputedStyle(document.body).getPropertyValue(`--tblr-${name}`).trim();
    if (!themeColorContext) {
        const canvas = document.createElement('canvas');
        canvas.width = 1;
        canvas.height = 1;
        themeColorContext = canvas.getContext('2d', {willReadFrequently: true});
    }
    // The canvas ignores a value it can't parse, which would silently leave the previous color in place
    themeColorContext.fillStyle = 'transparent';
    themeColorContext.fillStyle = value;
    if (!value || themeColorContext.fillStyle === 'rgba(0, 0, 0, 0)') {
        console.warn(`Unable to resolve the --tblr-${name} theme color`);
    }
    themeColorContext.clearRect(0, 0, 1, 1);
    themeColorContext.fillRect(0, 0, 1, 1);
    return toRgbColor(themeColorContext.getImageData(0, 0, 1, 1).data, opacity);
};

// Hue (0-360) of a #rrggbb color, or null for a gray (e.g. the inverted accent), which doesn't have one
const hueOf = (hexColor) => {
    const [red, green, blue] = [1, 3, 5].map((start) => Number.parseInt(hexColor.slice(start, start + 2), 16) / 255);
    const max = Math.max(red, green, blue);
    const chroma = max - Math.min(red, green, blue);
    if (chroma < 0.15) return null;
    let hue;
    if (max === red) hue = ((green - blue) / chroma) % 6;
    else if (max === green) hue = (blue - red) / chroma + 2;
    else hue = (red - green) / chroma + 4;
    return (hue * 60 + 360) % 360;
};

// Keeps e.g. red, orange and pink apart, or green, lime and teal, while purple and pink still count as distinct
const MIN_SERIES_HUE_DISTANCE = 50;

const areHuesClose = (color, otherColor) => {
    const [hue, otherHue] = [hueOf(color), hueOf(otherColor)];
    if (hue === null || otherHue === null) return false;
    const distance = Math.abs(hue - otherHue);
    return Math.min(distance, 360 - distance) < MIN_SERIES_HUE_DISTANCE;
};

/*
 The first series of a chart is drawn in the accent color, which the user can pick freely, so the color of another
 series may be hard to tell apart from it. The first candidate distinct from every taken color is used, or the last
 one if none of them are.
*/
const distinctSeriesColor = (takenColors, candidates) =>
    candidates.find((candidate) => takenColors.every((taken) => !areHuesClose(candidate, taken)))
    ?? candidates.at(-1);

// Shared ApexCharts config for the metrics charts on the monitor detail pages
const baseAreaChartOptions = (noDataLabel, tooltipFormatter) => ({
    chart: {
        type: "area",
        fontFamily: "inherit",
        height: 240,
        parentHeightOffset: 0,
        toolbar: {
            show: false,
        },
        animations: {
            enabled: false,
        },
    },
    dataLabels: {
        enabled: false,
    },
    fill: {
        colors: [themeColor("primary", 0.16), themeColor("primary", 0.16)],
        type: "solid",
    },
    stroke: {
        width: 2,
        lineCap: "round",
        curve: "smooth",
    },
    noData: {
        text: noDataLabel,
        align: "center",
        verticalAlign: "middle",
    },
    series: [],
    tooltip: {
        enabled: true,
        x: {
            format: "yyyy/MM/dd HH:mm:ss",
        },
        y: {
            formatter: tooltipFormatter,
        },
        theme: "dark",
    },
    grid: {
        padding: {
            top: -20,
            right: 0,
            // ApexCharts 7 prefixes the day to the hour labels when the range crosses midnight, so the leftmost
            // label needs room not to be clipped
            left: 8,
            bottom: -4,
        },
        strokeDashArray: 4,
    },
    xaxis: {
        labels: {
            padding: 0,
            datetimeUTC: false
        },
        tooltip: {
            enabled: false,
        },
        axisBorder: {
            show: false,
        },
        type: "datetime",
    },
    yaxis: {
        // The incident markers sit on the zero line, so it always has to be the bottom of the chart
        min: 0,
        labels: {
            padding: 4,
        },
    },
    labels: [],
    annotations: {
        xaxis: [],
        points: [],
    },
    // ApexCharts can't resolve CSS color functions, so the theme color is resolved for it upfront
    colors: [themeColor("primary")],
    legend: {
        show: false,
    },
});

// Gaps (null values) are rendered as a dash instead of "null ms" in the tooltips
const formatWithUnit = (unit) => (val) => val === null || val === undefined ? "-" : val + unit;

const padToTwoDigits = (number) => String(number).padStart(2, '0');

// Formats a date in the same way as the tooltips of the charts do (yyyy/MM/dd HH:mm:ss, in the local time zone)
const formatChartTimestamp = (date) =>
    `${date.getFullYear()}/${padToTwoDigits(date.getMonth() + 1)}/${padToTwoDigits(date.getDate())} ` +
    `${padToTwoDigits(date.getHours())}:${padToTwoDigits(date.getMinutes())}:${padToTwoDigits(date.getSeconds())}`;

// Adds a chart marker: a vertical line and a point on the zero line, see addChartPoint
const addChartMarker = (annotations, timestamp, color, title, details) => {
    annotations.xaxis.push({
        x: timestamp,
        borderColor: color,
        strokeDashArray: 4,
    });
    addChartPoint(annotations, timestamp, color, title, details);
};

// Adds a point on the zero line, carrying the details in a tooltip. The details can be anything (e.g. the error
// message of a check), so they have to be escaped.
const addChartPoint = (annotations, timestamp, color, title, details) => {
    annotations.points.push({
        x: timestamp,
        y: 0,
        yAxisIndex: 0,
        marker: {
            size: 5,
            fillColor: color,
            strokeColor: '#fff',
            strokeWidth: 2,
        },
        tooltip: {
            enabled: true,
            theme: 'dark',
            text: `<strong>${escapeHtml(title)}</strong>` +
                `<div>${formatChartTimestamp(new Date(timestamp))}</div>` +
                (details ? `<div>${escapeHtml(details)}</div>` : ''),
        },
    });
};

// Builds the chart annotations marking the start and the end of the incidents that fall into the displayed range.
const buildIncidentAnnotations = (incidents, rangeStart, rangeEnd, labels, colors) => {
    const annotations = {xaxis: [], points: []};
    const isInRange = (timestamp) => timestamp >= rangeStart && timestamp <= rangeEnd;

    incidents.forEach(incident => {
        const startedAt = new Date(incident.startedAt).getTime();
        if (isInRange(startedAt)) {
            addChartMarker(annotations, startedAt, colors.started, labels.incidentStarted, incident.details);
        }
        if (incident.endedAt) {
            const endedAt = new Date(incident.endedAt).getTime();
            if (isInRange(endedAt)) {
                addChartMarker(annotations, endedAt, colors.resolved, labels.incidentResolved, incident.details);
            }
        }
    });
    return annotations;
};

/*
 Marks the checks that found the container restarted by its restart policy since the previous check, the same way the
 restart alerts do. The counts are only compared within the same container, as a recreated one starts from zero. A
 manual restart resets the count to zero too, so a lower count means one happened in between, and the restarts counted
 since then were done by the restart policy after it. The points arrive the oldest first, and only the checks whose
 count or container differs from the previous counted check, so every other check would compare equal anyway.
*/
const buildRestartAnnotations = (restartPoints, rangeStart, rangeEnd, labels, colors) => {
    const annotations = {xaxis: [], points: []};
    restartPoints.forEach((log, index) => {
        const previous = restartPoints[index - 1];
        const isInRange = log.timestamp >= rangeStart && log.timestamp <= rangeEnd;
        const isSameContainer = previous && log.containerCreatedAt !== null
            && log.containerCreatedAt === previous.containerCreatedAt;
        if (!isSameContainer || !isInRange) return;

        const baselineCount = log.restartCount < previous.restartCount ? 0 : previous.restartCount;
        if (log.restartCount > baselineCount) {
            const details = labels.containerRestartedDetails
                .replace('{delta}', String(log.restartCount - baselineCount))
                .replace('{total}', String(log.restartCount));
            addChartMarker(annotations, log.timestamp, colors.restarted, labels.containerRestarted, details);
        }
    });
    return annotations;
};

// The charts refresh at most this often, however often the monitor is checked
const MIN_AUTO_REFRESH_SECONDS = 30;

// Dispatched by a metrics block on every refresh of its auto-refresh, see metricsBlock
const METRICS_AUTO_REFRESHED_EVENT = 'metrics-auto-refreshed';

// The pickers of a custom range only have a precision of a minute, so an end without seconds stands for the end of that
// minute, otherwise the checks of the minute would be left out. Applied when a picked range is taken over, so the end of
// a query is always exact: an end with seconds (typed in) is left as it is, just like the end of a zoom
const inclusiveRangeEnd = (to) => {
    const end = new Date(to);
    return end.getSeconds() === 0 && end.getMilliseconds() === 0 ? new Date(end.getTime() + 59_999).toISOString() : to;
};

// The time range displayed by a metrics chart: the selected period up to now, or the selected range. Not the range of the
// series, as an incident is always a bit newer than the log of the check causing it, and HTTP monitors don't log failed
// checks at all. The end of a period is extended by newer data, in case the local clock lags behind the server's. The
// timestamps of the series are the oldest first.
const metricsChartRange = (query, now, timestamps, incidents) => {
    if (!query.period) {
        return {start: Date.parse(query.from), end: Date.parse(query.to)};
    }
    // Not spread into Math.max, as a flapping monitor can have more incidents than the maximum number of arguments
    const newest = incidents.reduce(
        (latest, incident) => Math.max(latest, incident.endedAt ?? incident.startedAt),
        timestamps.at(-1) ?? now,
    );
    return {start: now - isoDurationToMillis(query.period), end: Math.max(now, newest)};
};

/*
 Whether a picked range (of a metrics block, or of a list filter) is wrong, by its start, its end, and the two of them
 together. An end is an ISO-8601 timestamp, null if it's empty, or undefined if what was typed in is not a valid date and
 time. Both of them are required.
*/
const rangeErrorsOf = (from, to) => ({
    from: !from,
    to: !to,
    range: !!from && !!to && Date.parse(from) >= Date.parse(to),
});

// How long a picked range waits after its last change (or after the calendar of a picker is closed) before it's applied,
// so it's fetched once, not at every change, e.g. when both of its ends are picked one by one
const RANGE_APPLY_DELAY_MS = 1000;

const hasRangeError = (errors) => Object.values(errors).some(Boolean);

// The period selected on a chart, widened to whole seconds, as the pickers show at most seconds
const zoomedMetricsRange = (min, max) => ({
    from: new Date(Math.floor(min / 1000) * 1000).toISOString(),
    to: new Date(Math.ceil(max / 1000) * 1000).toISOString(),
});

// The days the picker of one end of a range can pick: not after the day of its end in the picker of its start, and
// not before the day of its start in the picker of its end. The times of the same day are checked by the validation.
const rangeDayLimits = (end, range) => {
    const otherEnd = end === 'from' ? range.to : range.from;
    const day = otherEnd ? toDateTimeLocalValue(otherEnd).split('T')[0] : undefined;
    return end === 'from' ? {max: day} : {min: day};
};

/*
 The draft of a custom range, picked by two rangePickers nested into the component that has it: the errors are shown
 right away, but the range is only applied (by the applyRangeDraft() of the component) once it's valid, the pickers
 have stopped changing, and their calendars are closed.
*/
const rangeDraft = () => ({
    // What the pickers hold, see rangePicker
    rangeDraft: {from: null, to: null},
    rangeErrors: {},
    rangeApplyTimeoutId: null,
    isRangeCalendarOpen: false,

    // Called by the pickers, see rangePicker
    pickRangeEnd(end, value) {
        this.rangeDraft = {...this.rangeDraft, [end]: value};
        this.rangeErrors = rangeErrorsOf(this.rangeDraft.from, this.rangeDraft.to);
        this.scheduleRangeApply();
    },

    setRangeCalendarOpen(isOpen) {
        this.isRangeCalendarOpen = isOpen;
        this.scheduleRangeApply();
    },

    // A calendar opened and closed without picking anything leaves the component alone, as there is no valid range
    scheduleRangeApply() {
        clearTimeout(this.rangeApplyTimeoutId);
        const {from, to} = this.rangeDraft;
        if (this.isRangeCalendarOpen || hasRangeError(rangeErrorsOf(from, to))) return;
        this.rangeApplyTimeoutId = setTimeout(() => this.applyRangeDraft(), RANGE_APPLY_DELAY_MS);
    },

    // Sets the pickers to the given range (empties them by default), dropping what's waiting to be applied
    resetRangeDraft(range = {from: null, to: null}) {
        clearTimeout(this.rangeApplyTimeoutId);
        this.rangeDraft = range;
        this.rangeErrors = {};
    },
});

/*
 The picker of one end ('from' or 'to') of a custom range, nested into the x-data of the component that has its
 rangeDraft (see above). The two of them work as one range picker: what's picked lands in the rangeDraft, which
 validates the range, and limits the days of the other picker.
*/
const rangePicker = (end) => ({
    ...dateTimePickerField(),

    init() {
        this.setPickedDateTime(this.rangeDraft[end]);
        // The range is also changed by selecting an interval on the chart, and cleared by selecting a period
        this.$watch(`rangeDraft.${end}`, (value) => {
            if (value !== undefined && value !== this.pickedRangeEnd()) this.setPickedDateTime(value);
        });
    },

    // Null if the picker is empty, undefined if it holds an invalid value
    pickedRangeEnd() {
        if (!this.pickedDate && !this.pickedTime) return null;
        return this.pickedDateTimeAsIso() ?? undefined;
    },

    // Called by the picker on every change, see dateTimePickerField
    validateDateTime() {
        this.pickRangeEnd(end, this.pickedRangeEnd());
    },

    // What's picked while the calendar is open (e.g. while the time picker is dragged) is only shown once it's closed
    initRangePicker(element) {
        this.initDateTimePicker(element, () => this.dayLimits());
        element.addEventListener('shown.bs.datepicker', () => this.setRangeCalendarOpen(true));
        element.addEventListener('hidden.bs.datepicker', () => this.setRangeCalendarOpen(false));
    },

    dayLimits() {
        return rangeDayLimits(end, this.rangeDraft);
    },
});

const nullableNumberOf = (value) => value === null || value === undefined ? null : Number(value);

/*
 The series of the metrics charts. A point is a bucket of the checks of the period (see MonitorChartService), at the
 average time of its checks. Each measurement is drawn as the average of its bucket, with a band from its lowest to its
 highest reading behind it. The bands come after the measurements and are always there, even without any reading, so
 the colors, the axes and the tooltip rows of the series keep their places.
*/
const chartSeries = (name, type, timestamps, values) => ({
    name,
    type,
    data: timestamps.map((x, index) => ({x, y: nullableNumberOf(values[index])})),
});

const bandSeries = (name, timestamps, lowest, highest) => ({
    name,
    type: 'rangeArea',
    data: timestamps.map((x, index) => ({
        x,
        y: lowest[index] === null || highest[index] === null ? null : [Number(lowest[index]), Number(highest[index])],
    })),
});

const toLatencyChartData = (series, labels) => ({
    series: [
        chartSeries(labels.latency, 'area', series.timestamps, series.latencies),
        bandSeries(labels.latencyRange, series.timestamps, series.lowestLatencies, series.highestLatencies),
    ],
});

// The opacity of the bands of the lowest to the highest readings, drawn in the color of the series they belong to
const RANGE_BAND_OPACITY = 0.3;

/*
 The shared tooltip of the metrics charts, with the value of every visible series at the hovered point, formatted by the
 formatter of the same index. It's built here, because once a chart has a band (a range series), ApexCharts shows
 every series of it as a range, the ones with a single value too. A band shows its lowest and highest reading.
*/
const metricsChartTooltip = (formatters) => ({dataPointIndex, w}) => {
    const rows = w.config.series.map((series, index) => {
        const point = series.data[dataPointIndex];
        if (!point || w.globals.collapsedSeriesIndices.includes(index)) {
            return '';
        }
        const format = formatters[index];
        const value = Array.isArray(point.y) ? point.y.map(format).join(' – ') : format(point.y);
        return tooltipRow(w.globals.colors[index], series.name, value, index + 1);
    });
    const hovered = w.config.series.map(series => series.data[dataPointIndex]).find(Boolean);
    const title = hovered ? formatChartTimestamp(new Date(hovered.x)) : '';
    return `<div class="apexcharts-tooltip-title">${title}</div>${rows.join('')}`;
};

const tooltipRow = (color, label, value, order) =>
    `<div class="apexcharts-tooltip-series-group apexcharts-active" style="order: ${order}; display: flex;">` +
    `<span class="apexcharts-tooltip-marker" style="color: ${color}">` +
    '<svg viewBox="0 0 12 12" aria-hidden="true"><circle cx="6" cy="6" r="5" fill="currentColor"></circle></svg>' +
    '</span>' +
    '<div class="apexcharts-tooltip-text"><div class="apexcharts-tooltip-y-group">' +
    `<span class="apexcharts-tooltip-text-y-label">${escapeHtml(label)}: </span>` +
    `<span class="apexcharts-tooltip-text-y-value">${escapeHtml(value)}</span>` +
    '</div></div></div>';

const latencyChartOptions = (chartLabels) => {
    const latencyFormatter = formatWithUnit(" ms");
    const options = baseAreaChartOptions(chartLabels.noData, latencyFormatter);
    const latencyColor = themeColor("primary");
    return {
        ...options,
        colors: [latencyColor, latencyColor],
        fill: {type: "solid", opacity: [0.16, RANGE_BAND_OPACITY]},
        stroke: {...options.stroke, width: [2, 0]},
        tooltip: {
            ...options.tooltip,
            shared: true,
            custom: metricsChartTooltip([latencyFormatter, latencyFormatter]),
        },
    };
};

// The shared lifecycle of the metrics blocks on the monitor detail pages: polls the stats, the series and the incidents
// of the monitor in the selected period, and renders them with the type specific chart options and data transformation
const metricsBlock = ({
    monitorId,
    isMonitorEnabled,
    uptimeCheckInterval,
    chartLabels,
    period,
    chartPath,
    chartElementId,
    buildChartOptions,
    toChartData,
    // Series that start collapsed, still listed in the legend so they can be toggled on
    initiallyHiddenSeries = [],
    // The series listed in the legend, with the band of each of them, if it has one. A band has no legend item of its
    // own, it's shown and hidden together with its series
    legendedSeries = [],
    // Markers of a monitor type's own, derived from its chart data, shown alongside the incident markers
    buildLogAnnotations = null,
    // Horizontal lines of a monitor type's own, derived from its chart data, and the chart options that depend on its
    // data too (e.g. the y axis that keeps the lines in sight)
    buildExtraOptions = null,
}) => {
    return {
        isMonitorEnabled,
        chart: null,
        previousData: null,
        pollInterval: Math.max(MIN_AUTO_REFRESH_SECONDS, uptimeCheckInterval) * 1000,
        isAutoRefreshEnabled: false,
        intervalId: null,
        lastResponse: null,
        chartLabels,
        markerColors: {},
        // Only an explicit change of the period shows the loader, the auto-refresh keeps showing the stale data instead
        isPeriodLoading: false,
        // An ISO-8601 duration, bound to the period selector of the block, empty while a custom range is shown
        period,
        // What the charts and the stats show: either a period until now ({period}), or a range ({from, to})
        query: {period},
        // What the pickers of the custom range hold, which is shown once it's valid, and they haven't changed for a while
        ...rangeDraft(),
        // The series are only added by the first update, so they cannot be collapsed before that
        hasCollapsedInitialSeries: false,

        now() {
            return Date.now();
        },

        init() {
            this.initializeChart();
            // The inverted accent is dark in the light mode and light in the dark one
            window.addEventListener(THEME_CHANGE_EVENT, () => this.applyThemeColors());
            this.startPolling();
            if (!this.isAutoRefreshEnabled) {
                this.stopPolling();
            }
            this.$watch('isAutoRefreshEnabled', (value) => {
                if (value) {
                    this.resumePolling();
                } else {
                    this.stopPolling();
                }
            });
            this.$watch('query', () => this.refreshPeriod());
            this.$watch('period', (value) => this.selectPeriod(value));
        },

        // A picked period clears the custom range
        selectPeriod(value) {
            if (!value) return;
            this.resetRangeDraft();
            if (this.query.period !== value) {
                this.query = {period: value};
            }
        },

        // Called once the picked range is valid, see rangeDraft
        applyRangeDraft() {
            const {from, to} = this.rangeDraft;
            const end = inclusiveRangeEnd(to);
            if (from !== this.query.from || (to !== this.query.to && end !== this.query.to)) {
                this.showRange({from, to: end});
            }
        },

        // Selecting an interval on the chart narrows the period down to it, right away
        zoomTo(min, max) {
            if (!Number.isFinite(min) || !Number.isFinite(max)) return;
            const range = zoomedMetricsRange(min, max);
            if (range.from >= range.to) return;
            this.resetRangeDraft(range);
            this.showRange(range);
        },

        // A custom range clears the period selector
        showRange(range) {
            this.period = '';
            this.query = range;
        },

        refreshPeriod() {
            this.previousData = null;
            this.isPeriodLoading = true;
            return this.pollEndpoint();
        },

        chartUrl() {
            return `/api/internal/monitor-charts/${chartPath}/${monitorId}?${new URLSearchParams(this.query)}`;
        },

        startPolling() {
            this.pollEndpoint();
            this.intervalId = setInterval(() => {
                // A range that is over has nothing new to show
                if (this.isRangeOver()) return;
                this.pollEndpoint();
                // Lets the rest of the block follow the auto-refresh, e.g. a list of the same period, see pushHeartbeatList
                this.$dispatch(METRICS_AUTO_REFRESHED_EVENT);
            }, this.pollInterval);
        },

        // Unlike the first load, turning the auto-refresh back on is a refresh, so the rest of the block catches up too
        resumePolling() {
            this.startPolling();
            this.$dispatch(METRICS_AUTO_REFRESHED_EVENT);
        },

        isRangeOver() {
            return !!this.query.to && Date.parse(this.query.to) < this.now();
        },

        stopPolling() {
            if (this.intervalId) {
                clearInterval(this.intervalId);
                this.intervalId = null;
            }
        },

        initializeChart() {
            this.markerColors = {
                started: themeColor("red"),
                resolved: themeColor("green"),
                restarted: themeColor("yellow"),
                interval: themeColor("green"),
                deadline: themeColor("red"),
                failure: themeColor("red"),
                missed: themeColor("orange"),
                // A mid gray, which reads on both the light and the dark background
                paused: themeColor("gray-500"),
            };
            const options = buildChartOptions(this.chartLabels);
            this.chart = new ApexCharts(document.getElementById(chartElementId), {
                ...options,
                chart: {
                    ...options.chart,
                    zoom: {enabled: true, type: 'x'},
                    events: {
                        zoomed: (_, {xaxis}) => this.zoomTo(xaxis.min, xaxis.max),
                        legendClick: (_, seriesIndex) => this.toggleBandOf(seriesIndex),
                        // The legend is rendered anew by every update, toggling a series included
                        updated: () => this.hideBandLegendItems(),
                        mounted: () => this.hideBandLegendItems(),
                    },
                },
            });
            this.chart.render();
        },

        // The bands come after the series of the legend (see legendedSeries), and ApexCharts lists all of them
        hideBandLegendItems() {
            if (!legendedSeries.length) return;
            document.getElementById(chartElementId)?.querySelectorAll('.apexcharts-legend-series').forEach(item => {
                if (Number(item.getAttribute('rel')) > legendedSeries.length) item.style.display = 'none';
            });
        },

        toggleBandOf(seriesIndex) {
            const name = this.chart.w.config.series[seriesIndex]?.name;
            const band = legendedSeries.find(series => series.name === name)?.band;
            if (band) this.chart.toggleSeries(band);
        },

        // The colors are resolved upfront for ApexCharts, so they have to be resolved again when the theme changes
        applyThemeColors() {
            const {colors, fill} = buildChartOptions(this.chartLabels);
            this.chart.updateOptions({colors, fill});
        },

        async pollEndpoint() {
            const requestedQuery = this.query;
            try {
                const response = await fetch(this.chartUrl());
                if (!response.ok) {
                    console.error('Error fetching data:', response.status);
                    return;
                }
                const rawData = await response.json();
                // The period has been changed in the meantime, so this response is outdated
                if (requestedQuery !== this.query) {
                    return;
                }
                this.lastResponse = rawData;
                const transformedData = this.transformData(rawData);
                // The range follows the clock, so comparing it too would re-render the same data on every poll
                const {range, ...displayedData} = transformedData;

                if (!this.previousData || JSON.stringify(displayedData) !== JSON.stringify(this.previousData)) {
                    this.updateChart(transformedData);
                    this.previousData = displayedData;
                }
            } catch (error) {
                console.error('Error during polling:', error);
            } finally {
                // Only the response of the currently selected period can end the loading of a period change
                if (requestedQuery === this.query) {
                    this.isPeriodLoading = false;
                }
            }
        },

        transformData(rawData) {
            const {series, incidents} = rawData;
            const range = metricsChartRange(this.query, this.now(), series.timestamps, incidents);
            const annotations = buildIncidentAnnotations(
                incidents, range.start, range.end, this.chartLabels, this.markerColors,
            );
            if (buildLogAnnotations) {
                const logAnnotations = buildLogAnnotations(
                    rawData, range.start, range.end, this.chartLabels, this.markerColors,
                );
                annotations.xaxis.push(...logAnnotations.xaxis);
                annotations.points.push(...logAnnotations.points);
            }
            if (!buildExtraOptions) {
                return {...toChartData(series, this.chartLabels), annotations, range};
            }
            const {yaxisAnnotations, options} = buildExtraOptions(rawData, this.chartLabels, this.markerColors);
            return {
                ...toChartData(series, this.chartLabels),
                annotations: {...annotations, yaxis: yaxisAnnotations},
                options,
                range,
            };
        },

        updateChart(newData) {
            // ApexCharts replaces (instead of merging) the arrays of the options, so the outdated markers are dropped
            this.chart.updateOptions({
                series: newData.series,
                annotations: newData.annotations,
                // The axis spans the whole period, otherwise it would only fit the logs and cut off the newest markers
                xaxis: {min: newData.range.start, max: newData.range.end},
                ...newData.options,
            });
            /*
             Collapsed once, on the update that first puts the series on the chart. Doing it on every update would
             undo a toggle the viewer made, and ApexCharts keeps the collapsed state across updates on its own.
            */
            if (!this.hasCollapsedInitialSeries && newData.series.length) {
                this.hasCollapsedInitialSeries = true;
                initiallyHiddenSeries.forEach(name => this.chart.hideSeries(name));
            }
        },
    };
};

const httpMetricsBlock = (monitorId, isMonitorEnabled, uptimeCheckInterval, chartLabels, period) =>
    metricsBlock({
        monitorId,
        isMonitorEnabled,
        uptimeCheckInterval,
        chartLabels,
        period,
        chartPath: 'http',
        chartElementId: 'monitor-details-latency-chart',
        buildChartOptions: latencyChartOptions,
        toChartData: toLatencyChartData,
    });

// Latency and packet loss share a single chart, each of them with an axis of its own
const icmpChartOptions = (chartLabels) => {
    const options = baseAreaChartOptions(chartLabels.noData, null);
    const latencyColor = themeColor("primary");
    const packetLossColor = distinctSeriesColor([latencyColor], [themeColor("orange"), themeColor("purple")]);
    const latencyFormatter = formatWithUnit(" ms");
    const packetLossFormatter = formatWithUnit("%");
    return {
        ...options,
        chart: {...options.chart, type: "line"},
        colors: [latencyColor, packetLossColor, latencyColor, packetLossColor],
        fill: {
            type: "solid",
            opacity: [0.16, 1, RANGE_BAND_OPACITY, RANGE_BAND_OPACITY],
        },
        stroke: {...options.stroke, width: [2, 2, 0, 0]},
        tooltip: {
            ...options.tooltip,
            shared: true,
            custom: metricsChartTooltip(
                [latencyFormatter, packetLossFormatter, latencyFormatter, packetLossFormatter],
            ),
        },
        // Each band is drawn on the axis of the series it belongs to
        yaxis: [
            {
                seriesName: [chartLabels.latency, chartLabels.latencyRange],
                min: 0,
                labels: {padding: 4, formatter: (val) => Math.round(val) + " ms"},
            },
            {
                seriesName: [chartLabels.packetLoss, chartLabels.packetLossRange],
                opposite: true,
                min: 0,
                max: 100,
                labels: {padding: 4, formatter: (val) => Math.round(val) + "%"},
            },
        ],
        legend: {
            show: true,
        },
    };
};

const icmpMetricsBlock = (monitorId, isMonitorEnabled, uptimeCheckInterval, chartLabels, period) =>
    metricsBlock({
        monitorId,
        isMonitorEnabled,
        uptimeCheckInterval,
        chartLabels,
        period,
        chartPath: 'icmp',
        chartElementId: 'icmp-monitor-details-metrics-chart',
        buildChartOptions: icmpChartOptions,
        legendedSeries: [
            {name: chartLabels.latency, band: chartLabels.latencyRange},
            {name: chartLabels.packetLoss, band: chartLabels.packetLossRange},
        ],
        toChartData: (series, labels) => ({
            series: [
                chartSeries(labels.latency, 'area', series.timestamps, series.latencies),
                chartSeries(labels.packetLoss, 'line', series.timestamps, series.packetLossPercentages),
                bandSeries(labels.latencyRange, series.timestamps, series.lowestLatencies, series.highestLatencies),
                bandSeries(
                    labels.packetLossRange,
                    series.timestamps,
                    series.lowestPacketLossPercentages,
                    series.highestPacketLossPercentages,
                ),
            ],
        }),
    });

const tcpMetricsBlock = (monitorId, isMonitorEnabled, uptimeCheckInterval, chartLabels, period) =>
    metricsBlock({
        monitorId,
        isMonitorEnabled,
        uptimeCheckInterval,
        chartLabels,
        period,
        chartPath: 'tcp',
        chartElementId: 'tcp-monitor-details-latency-chart',
        buildChartOptions: latencyChartOptions,
        toChartData: toLatencyChartData,
    });

const dnsMetricsBlock = (monitorId, isMonitorEnabled, uptimeCheckInterval, chartLabels, period) =>
    metricsBlock({
        monitorId,
        isMonitorEnabled,
        uptimeCheckInterval,
        chartLabels,
        period,
        chartPath: 'dns',
        chartElementId: 'dns-monitor-details-latency-chart',
        buildChartOptions: latencyChartOptions,
        toChartData: toLatencyChartData,
    });

const BYTES_IN_MIB = 1048576;

// Shared by the chart and the stat cards (called from their Alpine expressions), so both show the same figure
const bytesToMib = (bytes) => bytes != null ? Number.parseFloat((bytes / BYTES_IN_MIB).toFixed(1)) : null;

/*
 A container's CPU and memory share one chart on two axes. Neither is capped the way a packet loss percentage is:
 CPU goes above 100% on several cores, and the memory ceiling is whatever the container was given.
*/
const dockerResourceChartOptions = (chartLabels) => {
    const options = baseAreaChartOptions(chartLabels.noData, null);
    const cpuUsageColor = themeColor("primary");
    const memoryUsageColor = distinctSeriesColor(
        [cpuUsageColor],
        [themeColor("green"), themeColor("purple"), themeColor("orange")],
    );
    const memoryLimitColor = distinctSeriesColor(
        [cpuUsageColor, memoryUsageColor],
        [themeColor("red"), themeColor("gray-500")],
    );
    const cpuFormatter = formatWithUnit("%");
    const memoryFormatter = formatWithUnit(" MiB");
    return {
        ...options,
        chart: {...options.chart, type: "line"},
        colors: [cpuUsageColor, memoryUsageColor, memoryLimitColor, cpuUsageColor, memoryUsageColor],
        fill: {
            type: "solid",
            opacity: [0.16, 1, 1, RANGE_BAND_OPACITY, RANGE_BAND_OPACITY],
        },
        // The ceiling is a boundary rather than a measurement, so it is dashed instead of drawn like the readings
        stroke: {...options.stroke, width: [2, 2, 1, 0, 0], dashArray: [0, 0, 4, 0, 0]},
        tooltip: {
            ...options.tooltip,
            shared: true,
            custom: metricsChartTooltip(
                [cpuFormatter, memoryFormatter, memoryFormatter, cpuFormatter, memoryFormatter],
            ),
        },
        // Two scales: the memory limit and the band of the memory usage share the scale of the memory usage
        yaxis: [
            {
                seriesName: [chartLabels.cpuUsage, chartLabels.cpuUsageRange],
                min: 0,
                labels: {padding: 4, formatter: (val) => Math.round(val) + "%"},
            },
            {
                seriesName: [chartLabels.memoryUsage, chartLabels.memoryLimit, chartLabels.memoryUsageRange],
                opposite: true,
                min: 0,
                labels: {padding: 4, formatter: (val) => Math.round(val) + " MiB"},
            },
        ],
        legend: {
            show: true,
        },
    };
};

const dockerMetricsBlock = (monitorId, isMonitorEnabled, uptimeCheckInterval, chartLabels, period) =>
    metricsBlock({
        monitorId,
        isMonitorEnabled,
        uptimeCheckInterval,
        chartLabels,
        period,
        chartPath: 'docker',
        chartElementId: 'docker-monitor-details-metrics-chart',
        buildChartOptions: dockerResourceChartOptions,
        legendedSeries: [
            {name: chartLabels.cpuUsage, band: chartLabels.cpuUsageRange},
            {name: chartLabels.memoryUsage, band: chartLabels.memoryUsageRange},
            {name: chartLabels.memoryLimit},
        ],
        toChartData: (series, labels) => ({
            series: [
                chartSeries(labels.cpuUsage, 'area', series.timestamps, series.cpuUsagePercentages),
                chartSeries(labels.memoryUsage, 'line', series.timestamps, series.memoryUsageBytes.map(bytesToMib)),
                chartSeries(labels.memoryLimit, 'line', series.timestamps, series.memoryLimitBytes.map(bytesToMib)),
                bandSeries(
                    labels.cpuUsageRange,
                    series.timestamps,
                    series.lowestCpuUsagePercentages,
                    series.highestCpuUsagePercentages,
                ),
                bandSeries(
                    labels.memoryUsageRange,
                    series.timestamps,
                    series.lowestMemoryUsageBytes.map(bytesToMib),
                    series.highestMemoryUsageBytes.map(bytesToMib),
                ),
            ],
        }),
        /*
         A container started without a memory limit reports the host's whole RAM as one, which would dwarf the usage
         and flatten it against the bottom of the scale. So the ceiling stays off until it is asked for.
        */
        initiallyHiddenSeries: [chartLabels.memoryLimit],
        buildLogAnnotations: (rawData, ...rest) => buildRestartAnnotations(rawData.restarts, ...rest),
    });

const DURATION_UNITS = [['d', 86400], ['h', 3600], ['m', 60], ['s', 1]];

// A duration given in seconds, in its largest unit and the one after it, e.g. 1m 30s, 1d 2h or 45s
const formatSeconds = (seconds) => {
    if (seconds === null || seconds === undefined) return '-';
    const total = Math.round(seconds);
    const amounts = DURATION_UNITS.map(([unit, size], index) =>
        [unit, Math.floor((index === 0 ? total : total % DURATION_UNITS[index - 1][1]) / size)]);
    const firstNonZero = amounts.findIndex(([, amount]) => amount > 0);
    const largest = firstNonZero === -1 ? amounts.length - 1 : firstNonZero;
    const shown = amounts.slice(largest, largest + 2).filter(([, amount], index) => index === 0 || amount > 0);
    return shown.map(([unit, amount]) => `${amount}${unit}`).join(' ');
};

// The steps of the axis of the gaps, whole durations, so its labels are e.g. 30s, 1m, 1m 30s instead of 37s, 74s, 111s
const GAP_AXIS_STEPS = [1, 2, 5, 10, 15, 30, 60, 120, 300, 600, 900, 1800, 3600, 7200, 10800, 21600, 43200, 86400];
const MAX_GAP_AXIS_TICKS = 6;

const gapAxis = (scale) => ({
    // The markers sit on the zero line, so it always has to be the bottom of the chart
    min: 0,
    ...scale,
    labels: {padding: 4, formatter: formatSeconds},
});

// Reaches above both the highest gap and the deadline, so the line of the latter is always in sight
const gapAxisScale = (highest) => {
    const step = GAP_AXIS_STEPS.find(candidate => highest / candidate < MAX_GAP_AXIS_TICKS)
        ?? Math.ceil(highest / MAX_GAP_AXIS_TICKS / 86400) * 86400;
    const tickAmount = Math.floor(highest / step) + 1;
    return {max: tickAmount * step, tickAmount};
};

const REFERENCE_LABEL_INSET = 6;
const LONE_GAP_MARKER_SIZE = 4;
const PAUSE_BAND_OPACITY = 0.15;

const referenceLine = (seconds, color, label, side) => ({
    y: seconds,
    borderColor: color,
    strokeDashArray: 5,
    label: {
        text: `${label}: ${formatSeconds(seconds)}`,
        position: side,
        textAnchor: side === 'left' ? 'start' : 'end',
        // Clear of a marker at the edge of the chart, e.g. of an incident that was resolved just now
        offsetX: side === 'left' ? REFERENCE_LABEL_INSET : -REFERENCE_LABEL_INSET,
        borderWidth: 0,
        style: {background: 'transparent', color},
    },
});

/*
 The heartbeat interval and the deadline of a push monitor (the interval and the grace period), as they are set at the
 time of the response, so a change of the settings is shown by the next refresh. A gap above the deadline was a missed
 heartbeat. The "no data" label is only shown if there are no dots either, as the dots of e.g. a monitor that stopped
 sending heartbeats have no gaps between them.
*/
const buildHeartbeatExtraOptions = (rawData, labels, colors) => {
    const {heartbeatInterval, gracePeriod, series} = rawData;
    const deadline = heartbeatInterval + gracePeriod;
    const gaps = series.longestGaps.filter(gap => gap !== null);
    const highestGap = Math.max(0, ...gaps);
    const hasData = series.timestamps.length > 0;
    // A monitor that was disabled for the whole period has its pause shown instead
    const hasPauses = rawData.pauses.length > 0;
    return {
        yaxisAnnotations: hasData ? [
            // At the opposite ends, so their labels don't overlap if the lines are close to each other
            referenceLine(heartbeatInterval, colors.interval, labels.heartbeatInterval, 'left'),
            referenceLine(deadline, colors.deadline, labels.heartbeatDeadline, 'right'),
        ] : [],
        options: {
            yaxis: gapAxis(gapAxisScale(Math.max(highestGap, deadline))),
            noData: {text: hasData || hasPauses ? '' : labels.noData},
            // A line of a single point draws nothing, e.g. of a nightly job in a day, so that point gets a marker
            markers: {size: gaps.length === 1 ? LONE_GAP_MARKER_SIZE : 0},
        },
    };
};

/*
 A dot on the zero line for every bucket with failures or missed heartbeats, red if it has a failure, its tooltip
 telling how many of each there were. They are annotations instead of series, because ApexCharts misplaces the hover
 markers and freezes the shared tooltip of the series that have no value at the hovered point, which the dots wouldn't
 have at most of the points. A bucket starting before the displayed range has its dot at the start of the range, so
 it's not cut in half by the edge of the chart. The times when the monitor was disabled, so nothing was recorded, are
 shaded, the one that is still going on until the end of the range.
*/
const buildHeartbeatSignalAnnotations = (rawData, rangeStart, rangeEnd, labels, colors) => {
    const annotations = {xaxis: [], points: []};
    rawData.pauses.forEach(pause => {
        const start = Math.max(pause.startedAt, rangeStart);
        const end = Math.min(pause.endedAt ?? rangeEnd, rangeEnd);
        if (end <= start) return;
        annotations.xaxis.push({
            x: start,
            x2: end,
            fillColor: colors.paused,
            opacity: PAUSE_BAND_OPACITY,
            borderColor: 'transparent',
            // Inside the band, from its start, as ApexCharts would center it on the start
            label: {
                text: labels.monitoringPaused,
                orientation: 'horizontal',
                position: 'top',
                textAnchor: 'start',
                offsetX: REFERENCE_LABEL_INSET,
                borderWidth: 0,
                style: {background: 'transparent', color: colors.paused},
            },
        });
    });
    const {timestamps, failures, missed} = rawData.series;
    timestamps.forEach((timestamp, index) => {
        const counts = [[labels.failures, failures[index]], [labels.missedHeartbeats, missed[index]]]
            .filter(([, count]) => count > 0);
        if (!counts.length) return;
        const color = failures[index] > 0 ? colors.failure : colors.missed;
        const title = counts.map(([label, count]) => `${label}: ${count}`).join(', ');
        addChartPoint(annotations, Math.max(timestamp, rangeStart), color, title, null);
    });
    return annotations;
};

/*
 How late the signals of a push monitor arrived: the longest time between a heartbeat or a failure and the signal
 before it in each bucket of the period, against the lines of the heartbeat interval and the deadline, see
 buildHeartbeatSignalAnnotations for the dots of the failures and the missed heartbeats. Only the buckets with a signal
 are sent (see PushHeartbeatLogRepository), so the line connects the signals of e.g. a nightly job. The legend names
 the dots too, in the colors that follow the one of the line.
*/
const heartbeatChartOptions = (chartLabels) => {
    const options = baseAreaChartOptions(chartLabels.noData, null);
    return {
        ...options,
        chart: {...options.chart, type: "line"},
        colors: [themeColor("primary"), themeColor("red"), themeColor("orange")],
        fill: {type: "solid", opacity: 1},
        // A gap is only known when the signal ending it arrives, so the line holds its last value until then, and
        // jumps there, instead of a slope suggesting a gap that grew bit by bit
        stroke: {...options.stroke, curve: "stepline"},
        markers: {size: 0},
        tooltip: {
            ...options.tooltip,
            shared: true,
            intersect: false,
            custom: metricsChartTooltip([formatSeconds]),
        },
        yaxis: gapAxis({}),
        legend: {
            show: true,
            showForSingleSeries: true,
            customLegendItems: [chartLabels.longestGap, chartLabels.failures, chartLabels.missedHeartbeats],
            onItemClick: {toggleDataSeries: false},
        },
    };
};

// A bucket without a gap (one with only missed heartbeats) is left out, so the line has no value missing
const toHeartbeatChartData = (series, labels) => {
    const line = chartSeries(labels.longestGap, 'line', series.timestamps, series.longestGaps);
    return {series: [{...line, data: line.data.filter(point => point.y !== null)}]};
};

const pushMetricsBlock = (monitorId, isMonitorEnabled, uptimeCheckInterval, chartLabels, period) =>
    metricsBlock({
        monitorId,
        isMonitorEnabled,
        uptimeCheckInterval,
        chartLabels,
        period,
        chartPath: 'push',
        chartElementId: 'push-monitor-details-heartbeat-chart',
        buildChartOptions: heartbeatChartOptions,
        toChartData: toHeartbeatChartData,
        buildLogAnnotations: buildHeartbeatSignalAnnotations,
        buildExtraOptions: buildHeartbeatExtraOptions,
    });

const hasNonNullValue = (obj) => Object.values(obj).some(value => value !== null);

const isValidUrl = (url) => {
    const urlPattern = /^(https?):\/\/[-a-zA-Z0-9+&@#/%?=~_|!:,.;]*[-a-zA-Z0-9+&@#/%=~_|]$/;
    return urlPattern.test(url);
};

// The server renders a value with a brace as a template over the meta values, and validates it once it's resolved
const isTemplate = (value) => value.includes('{');

const META_VALUE_KEY_PATTERN = /^[A-Za-z_][A-Za-z0-9_]*$/;
// The same characters as the ISO control characters of Java, which the server rejects in a meta value
const CONTROL_CHARACTER_PATTERN = /[\u0000-\u001F\u007F-\u009F]/;

const isValidSlug = (slug) => {
    const slugPattern = /^[a-z0-9_-]{1,50}/;
    return slugPattern.test(slug);
}

const blankError = (value, message) => !value || value.trim() === '' ? message : null;

const rangeError = (value, min, max, message) =>
    !value || Number.isNaN(Number(value)) || value < min || value > max ? message : null;

const isBlankNumber = (value) => value === '' || value == null;

// Tabler's number input restores the last value when its field is emptied, and clamps a typed one into its range. The
// forms need both as they are to flag them with their own errors, so the change and blur events of such values are
// swallowed before the plugin could see them. The buttons still keep to the range.
const initNumberInput = (wrapper) => {
    const input = wrapper.querySelector('input');
    const {tblrMin, tblrMax} = wrapper.dataset;
    const isUntouchable = () => {
        const value = input.value.trim();
        if (value === '') return true;
        const number = Number(value);
        return !Number.isNaN(number) && (number < Number(tblrMin) || (tblrMax !== undefined && number > Number(tblrMax)));
    };
    ['change', 'blur'].forEach(type => input.addEventListener(type, event => {
        if (isUntouchable()) {
            event.stopImmediatePropagation();
        }
    }));
    tabler.NumberInput.getOrCreateInstance(wrapper);
};

// Shared by the create/update forms of every entity, the forms provide resetState, populateFrom, validate and
// buildRequestBody
const upsertForm = ({api, entity, errorMessages, pagePath, entityLabel}) => ({
    errorMessages: errorMessages || {},
    isRequestLoading: false,
    formError: null,
    isUpdate: !!entity,
    entityId: entity?.id ?? null,
    isLoadingEntity: false,
    // Identifies the latest entity load, the responses of the earlier ones are discarded
    entityLoadId: 0,
    editTitle: null,

    init() {
        this.resetState();
    },

    // Points the form to the entity it saves: the one it was rendered for (none for a create form), or the one opened
    // from a list row by editFrom
    setEditTarget(target, editTitle) {
        Object.assign(this, {isUpdate: !!target, entityId: target?.id ?? null, editTitle});
    },

    loadEntity(entityId, onLoaded) {
        const loadId = ++this.entityLoadId;
        const isCurrentLoad = () => loadId === this.entityLoadId;
        return api.get(
            entityId,
            () => this.isLoadingEntity = true,
            async (response) => {
                const source = await response.json();
                if (!isCurrentLoad()) return;
                this.populateFrom(source);
                onLoaded(source);
                this.isLoadingEntity = false;
            },
            () => {
                if (isCurrentLoad()) this.isLoadingEntity = false;
            }
        );
    },

    // Keeps a load that is still in progress from populating the form after it has been reset, e.g. by closing the modal
    discardEntityLoad() {
        this.entityLoadId++;
        this.isLoadingEntity = false;
    },

    // Loads the entity of a list row, so the modal of the list updates it instead of creating a new one
    editFrom(entityId, title) {
        return this.loadEntity(entityId, (source) => this.setEditTarget(source, title));
    },

    // Loads the entity of a list row into the create form of the list, with the values its copy differs in
    cloneFrom(entityId, overrides) {
        return this.loadEntity(entityId, () => Object.assign(this, overrides));
    },

    submitForm() {
        this.validate();
        if (!hasNonNullValue(this.errors)) {
            this.upsert();
        }
    },

    handleConflict() {
        this.errors.name = this.errorMessages.nameAlreadyExists;
    },

    handleBadRequest(errorData) {
        this.formError = errorData.message;
    },

    async upsert() {
        const apiPath = '/api/v2' + pagePath;
        try {
            this.isRequestLoading = true;
            const response = await fetch(this.isUpdate ? `${apiPath}/${this.entityId}` : apiPath, {
                method: this.isUpdate ? 'PATCH' : 'POST',
                headers: jsonContentHeaders,
                body: JSON.stringify(this.buildRequestBody()),
            });
            if (response.ok) {
                const responseData = await response.json();
                if (this.isUpdate) {
                    window.location.reload();
                } else {
                    window.location.href = `${pagePath}/${responseData.id}`;
                }
            } else if (response.status === 409) {
                this.handleConflict();
            } else if (response.status === 400) {
                this.handleBadRequest(await response.json());
            } else {
                console.error(`Error creating/updating the ${entityLabel}:`, response.statusText);
                alert(`An error occurred while creating/updating the ${entityLabel}, refer to the console for more details`);
            }
        } catch (error) {
            console.error(`Error creating/updating the ${entityLabel}:`, error);
            alert(`An error occurred while creating/updating the ${entityLabel}. Please try again.`);
        } finally {
            this.isRequestLoading = false;
        }
    },
});

// Shared by every monitor type, the forms provide populateTypeFields, validateTypeFields and typeRequestBody
const monitorForm = ({
    api,
    pagePath,
    monitor,
    errorMessages,
    categorySelectId,
    isNameLocked,
    globalIntegrationCount,
    defaultIgnoreConnectivityCheck = false,
}) => ({
    ...upsertForm({api, entity: monitor, errorMessages, pagePath, entityLabel: 'monitor'}),
    globalIntegrationCount: globalIntegrationCount || 0,
    // The name of a monitor can't be changed while it's on a status page that is read-only
    isNameLocked: !!isNameLocked,

    resetState() {
        this.discardEntityLoad();
        this.setEditTarget(monitor || null, null, !!isNameLocked);
        this.populateFrom(monitor || null);
    },

    setEditTarget(target, editTitle, isNameLocked) {
        Object.assign(this, {isUpdate: !!target, entityId: target?.id ?? null, editTitle, isNameLocked});
    },

    populateFrom(source) {
        this.name = source?.name || '';
        this.displayName = source?.displayName || '';
        this.failureCountThreshold = source?.failureCountThreshold || 1;
        this.integrations = source?.integrations || [];
        this.category = source?.category || null;
        this.ignoreConnectivityCheck = source?.ignoreConnectivityCheck ?? defaultIgnoreConnectivityCheck;
        // A copy, so that an abandoned edit doesn't change the monitor the form was rendered with
        this.metaValues = {...source?.metaValues};
        this.newMetaValueKey = '';
        this.newMetaValueValue = '';
        this.isMetaValueAddable = false;
        resetCategorySelect(categorySelectId, this.category);
        this.populateTypeFields(source);
        this.errors = {};
        this.formError = null;
    },

    cloneFrom(monitorId, clonedName) {
        return this.loadEntity(monitorId, () => {
            this.name = clonedName;
            // Otherwise the clone would look exactly like the original wherever the monitors are shown
            this.displayName = '';
            this.regenerateUniqueFields();
        });
    },

    // Loads the monitor of a list row, so the modal of the list updates it instead of creating a new one
    editFrom(monitorId, title, isNameLocked) {
        return this.loadEntity(monitorId, (source) => this.setEditTarget(source, title, isNameLocked));
    },

    regenerateUniqueFields() {
    },

    validate() {
        this.errors = {};
        this.formError = null;
        this.validateName();
        this.validateCategory();
        this.validateFailureCountThreshold();
        this.validateTypeFields();
    },

    validateName() {
        this.errors.name = blankError(this.name, this.errorMessages.nameRequired);
    },

    validateCategory() {
        this.errors.category = this.category?.length > 100 ? this.errorMessages.categoryTooLong : null;
    },

    validateFailureCountThreshold() {
        this.errors.failureCountThreshold =
            rangeError(this.failureCountThreshold, 1, Infinity, this.errorMessages.failureCountThresholdInvalid);
    },

    // An empty value is a valid one
    validateNewMetaValue() {
        const key = this.newMetaValueKey;
        if (key !== '' && !META_VALUE_KEY_PATTERN.test(key)) {
            this.errors.newMetaValue = this.errorMessages.metaValueKeyInvalid;
        } else if (CONTROL_CHARACTER_PATTERN.test(this.newMetaValueValue)) {
            this.errors.newMetaValue = this.errorMessages.metaValueValueInvalid;
        } else {
            this.errors.newMetaValue = null;
        }
        this.isMetaValueAddable = key !== '' && this.errors.newMetaValue === null;
    },

    addMetaValue() {
        this.validateNewMetaValue();
        if (!this.isMetaValueAddable) return;
        this.metaValues[this.newMetaValueKey] = this.newMetaValueValue;
        this.newMetaValueKey = '';
        this.newMetaValueValue = '';
        this.isMetaValueAddable = false;
    },

    removeMetaValue(key) {
        delete this.metaValues[key];
    },

    handleBadRequest(errorData) {
        if (errorData.errorCode === 'MONITOR_NAME_CANNOT_BE_CHANGED') {
            this.errors.name = this.errorMessages.nameCannotBeChanged;
        } else {
            this.formError = errorData.message;
        }
    },

    buildRequestBody() {
        return {
            name: this.name,
            displayName: sanitizeTextInput(this.displayName),
            failureCountThreshold: this.failureCountThreshold,
            integrations: this.integrations,
            category: sanitizeTextInput(this.category),
            ignoreConnectivityCheck: this.ignoreConnectivityCheck,
            metaValues: this.metaValues,
            ...this.typeRequestBody(),
            ...(this.isUpdate ? {} : {enabled: true}),
        };
    },
});

/*
 The proxy of an HTTP or a TCP monitor can only be picked from the proxies of the YAML config. A monitor keeps a proxy
 that has been removed from the config since, until the field is changed, so an edit that does not touch it can't
 silently switch the monitor to a direct connection.
*/
const proxyField = (proxySelectId, configuredProxies, notConfiguredProxySuffix) => ({
    configuredProxies: configuredProxies || [],
    storedProxy: '',

    populateProxy(source) {
        // The list page edits every monitor through one shared modal, so the options are rebuilt on each populate:
        // the dangling proxy of one monitor must not be offered for the next one
        const proxy = source?.proxy || '';
        resetTomSelectState(proxySelectId, (ts) => {
            ts.clearOptions();
            this.configuredProxies.forEach(configured => ts.addOption({value: configured, text: configured}));
            if (proxy && !this.configuredProxies.includes(proxy)) {
                ts.addOption({value: proxy, text: `${proxy} ${notConfiguredProxySuffix}`});
            }
            if (proxy) {
                ts.addItem(proxy, true);
            }
        });
        // Clearing the widget re-binds it to Alpine, so the value is only set once it's done
        this.proxy = proxy;
        this.storedProxy = proxy;
    },

    validateProxy() {
        // Only an existing monitor may keep a proxy that was removed from the config since, a clone of it may not
        const isDangling = this.proxy && !this.configuredProxies.includes(this.proxy)
            && !(this.isUpdate && this.proxy === this.storedProxy);
        this.errors.proxy = isDangling ? this.errorMessages.proxyNotConfigured : null;
    },
});

const upsertHttpMonitorForm = (
    monitor,
    errorMessages,
    categorySelectId,
    isNameLocked,
    acceptedStatusCodeSelectId,
    supportedHttpStatusCodes,
    proxySelectId,
    configuredProxies,
    notConfiguredProxySuffix,
    globalIntegrationCount
) => ({
    ...monitorForm({
        api: httpMonitorApi,
        pagePath: '/http-monitors',
        monitor,
        errorMessages,
        categorySelectId,
        isNameLocked,
        globalIntegrationCount,
    }),
    ...proxyField(proxySelectId, configuredProxies, notConfiguredProxySuffix),
    supportedHttpStatusCodes: supportedHttpStatusCodes || [],

    populateTypeFields(source) {
        this.url = source?.url || '';
        this.sensitiveUrl = source?.sensitiveUrl ?? false;
        this.sslExpiryThreshold = source?.sslExpiryThreshold || 30;
        this.uptimeCheckInterval = source?.uptimeCheckInterval || 60;
        this.sslCheckEnabled = source?.sslCheckEnabled ?? false;
        this.latencyHistoryEnabled = source?.latencyHistoryEnabled ?? true;
        this.forceNoCache = source?.forceNoCache ?? true;
        this.followRedirects = source?.followRedirects ?? true;
        this.crossOriginHeaderPropagation = source?.crossOriginHeaderPropagation ?? false;
        this.requestMethod = source?.requestMethod || 'GET';
        this.selectedHttpStatusCodes = source?.expectedStatusCodes?.map(code => code.toString()) || [];
        this.expectedKeyword = source?.expectedKeyword || null;
        this.expectedKeywordCaseSensitive = source?.expectedKeywordCaseSensitive || false;
        this.expectedKeywordNegated = source?.expectedKeywordNegated || false;
        this.responseTimeThresholdMillis = source?.responseTimeThresholdMillis || null;
        // Copies, so that an abandoned edit doesn't change the monitor the form was rendered with
        this.requestHeaders = {...source?.requestHeaders};
        this.expectedHeaders = {...source?.expectedHeaders};
        this.requestBody = source?.requestBody || null;
        this.newRequestHeaderKey = '';
        this.newRequestHeaderValue = '';
        this.isRequestHeaderAddable = false;
        this.newExpectedHeaderKey = '';
        this.newExpectedHeaderValue = '';
        this.isExpectedHeaderAddable = false;

        resetTomSelectState(acceptedStatusCodeSelectId, (ts) => {
            this.selectedHttpStatusCodes.forEach(code => ts.addItem(code, true));
        });
        this.populateProxy(source);
    },

    isValidHttpHeaderName(headerName) {
        if (headerName === null || headerName === undefined || headerName === '') return true;
        const headerPattern = /^[a-zA-Z0-9!#$'*+-.^`|~_&%]+$/;
        return headerPattern.test(headerName);
    },

    validateNewHeader(headerKey, errorKey) {
        const isValidHeaderName = this.isValidHttpHeaderName(headerKey);
        this.errors[errorKey] = isValidHeaderName ? null : this.errorMessages.requestHeaderInvalid;
        return isValidHeaderName;
    },

    validateNewRequestHeader() {
        const isValidHeader = this.validateNewHeader(this.newRequestHeaderKey, 'newRequestHeader');
        this.isRequestHeaderAddable = isValidHeader && this.newRequestHeaderKey.trim() !== '' && this.newRequestHeaderValue.trim() !== '';
    },

    validateNewExpectedHeader() {
        const isValidHeader = this.validateNewHeader(this.newExpectedHeaderKey, 'newExpectedHeader');
        this.isExpectedHeaderAddable = isValidHeader && this.newExpectedHeaderKey.trim() !== '' && this.newExpectedHeaderValue.trim() !== '';
    },

    addRequestHeader() {
        this.validateNewRequestHeader();
        if (this.errors.newRequestHeader) return;
        this.requestHeaders[this.newRequestHeaderKey] = this.newRequestHeaderValue;
        this.newRequestHeaderKey = '';
        this.newRequestHeaderValue = '';
    },

    addExpectedHeader() {
        this.validateNewExpectedHeader();
        if (this.errors.newExpectedHeader) return;
        this.expectedHeaders[this.newExpectedHeaderKey] = this.newExpectedHeaderValue;
        this.newExpectedHeaderKey = '';
        this.newExpectedHeaderValue = '';
    },

    removeRequestHeader(key) {
        delete this.requestHeaders[key];
    },

    removeExpectedHeader(key) {
        delete this.expectedHeaders[key];
    },

    validateTypeFields() {
        this.validateUrl();
        this.validateProxy();
        this.validateSslExpiryThreshold();
        this.validateUptimeCheckInterval();
        this.validateResponseTimeThreshold();
        this.validateRequestBody();
    },

    validateUrl() {
        if (!this.url) {
            this.errors.url = this.errorMessages.urlRequired;
        } else {
            this.errors.url = isTemplate(this.url) || isValidUrl(this.url) ? null : this.errorMessages.urlInvalid;
        }
    },

    validateSslExpiryThreshold() {
        this.errors.sslExpiryThreshold =
            rangeError(this.sslExpiryThreshold, 0, Infinity, this.errorMessages.sslExpiryThresholdInvalid);
    },

    validateUptimeCheckInterval() {
        this.errors.uptimeCheckInterval =
            rangeError(this.uptimeCheckInterval, 5, Infinity, this.errorMessages.uptimeCheckIntervalInvalid);
    },

    validateResponseTimeThreshold() {
        this.errors.responseTimeThresholdMillis = this.responseTimeThresholdMillis === null
            ? null
            : rangeError(this.responseTimeThresholdMillis, 1, 30000, this.errorMessages.responseTimeThresholdInvalid);
    },

    validateRequestBody() {
        if (!this.requestBody || this.requestBody.trim() === '') {
            this.requestBody = null;
            this.errors.requestBody = null;
            return;
        }
        try {
            JSON.parse(this.requestBody);
            this.errors.requestBody = null;
        } catch (e) {
            this.errors.requestBody = this.errorMessages.requestBodyInvalid;
        }
    },

    typeRequestBody() {
        return {
            url: this.url,
            sensitiveUrl: this.sensitiveUrl,
            sslCheckEnabled: this.sslCheckEnabled,
            latencyHistoryEnabled: this.latencyHistoryEnabled,
            sslExpiryThreshold: this.sslExpiryThreshold,
            forceNoCache: this.forceNoCache,
            followRedirects: this.followRedirects,
            crossOriginHeaderPropagation: this.crossOriginHeaderPropagation,
            proxy: this.proxy || null,
            uptimeCheckInterval: this.uptimeCheckInterval,
            requestMethod: this.requestMethod,
            expectedStatusCodes: this.selectedHttpStatusCodes,
            expectedKeyword: sanitizeTextInput(this.expectedKeyword),
            expectedKeywordCaseSensitive: this.expectedKeywordCaseSensitive,
            expectedKeywordNegated: this.expectedKeywordNegated,
            responseTimeThresholdMillis: this.responseTimeThresholdMillis,
            requestHeaders: this.requestHeaders,
            expectedHeaders: this.expectedHeaders,
            requestBody: sanitizeTextInput(this.requestBody),
        };
    },
});

const upsertPushMonitorForm = (
    monitor,
    errorMessages,
    categorySelectId,
    isNameLocked,
    clipboardMessages,
    globalIntegrationCount,
) => ({
    ...monitorForm({
        api: pushMonitorApi,
        pagePath: '/push-monitors',
        monitor,
        errorMessages,
        categorySelectId,
        isNameLocked,
        globalIntegrationCount,
    }),
    clipboardMessages,

    populateTypeFields(source) {
        this.heartbeatInterval = source?.heartbeatInterval || 10;
        this.gracePeriod = source?.gracePeriod || 0;
        this.clientSecret = source?.clientSecret || createRandomSecret();
        this.heartbeatHistoryEnabled = source?.heartbeatHistoryEnabled ?? false;
    },

    regenerateUniqueFields() {
        this.clientSecret = createRandomSecret();
    },

    generateNewClientSecret() {
        this.clientSecret = createRandomSecret();
        this.validateClientSecret();
    },

    async copyHeartbeatUrlToClipboard(trigger) {
        const heartbeatUrl = `${window.location.origin}/api/v2/push-monitors/heartbeats/${this.clientSecret}`;
        try {
            await copyToClipboard(heartbeatUrl, trigger);
            showToast(this.clipboardMessages.copied, heartbeatUrl, 'status-green', true);
        } catch (error) {
            console.error('Error copying the heartbeat URL to the clipboard:', error);
            // The URL stays on the toast, so it can still be copied by hand
            showToast(this.clipboardMessages.copyFailed, heartbeatUrl, 'status-red', false);
        }
    },

    validateTypeFields() {
        this.validateHeartbeatInterval();
        this.validateGracePeriod();
        this.validateClientSecret();
    },

    validateHeartbeatInterval() {
        this.errors.heartbeatInterval =
            rangeError(this.heartbeatInterval, 10, Infinity, this.errorMessages.heartbeatIntervalInvalid);
    },

    validateGracePeriod() {
        const isInvalid = this.gracePeriod === undefined || this.gracePeriod === '' || Number.isNaN(Number(this.gracePeriod)) || this.gracePeriod < 0;
        this.errors.gracePeriod = isInvalid ? this.errorMessages.gracePeriodInvalid : null;
    },

    validateClientSecret() {
        this.clientSecret = sanitizeTextInput(this.clientSecret);
        const isInvalid = !this.clientSecret || this.clientSecret.length < 36;
        this.errors.clientSecret = isInvalid ? this.errorMessages.clientSecretInvalid : null;
    },

    handleConflict() {
        this.errors.name = this.errorMessages.nameOrClientSecretAlreadyExists;
        this.errors.clientSecret = this.errorMessages.nameOrClientSecretAlreadyExists;
    },

    typeRequestBody() {
        return {
            heartbeatInterval: this.heartbeatInterval,
            gracePeriod: this.gracePeriod,
            clientSecret: this.clientSecret,
            heartbeatHistoryEnabled: this.heartbeatHistoryEnabled,
        };
    },
});

const upsertIcmpMonitorForm = (monitor, errorMessages, categorySelectId, isNameLocked, globalIntegrationCount) => ({
    ...monitorForm({
        api: icmpMonitorApi,
        pagePath: '/icmp-monitors',
        monitor,
        errorMessages,
        categorySelectId,
        isNameLocked,
        globalIntegrationCount,
    }),

    populateTypeFields(source) {
        this.host = source?.host || '';
        this.uptimeCheckInterval = source?.uptimeCheckInterval || 60;
        this.packetCount = source?.packetCount || 3;
        this.timeoutSeconds = source?.timeoutSeconds || 5;
        this.packetLossThreshold = source?.packetLossThreshold || 100;
        this.metricsHistoryEnabled = source?.metricsHistoryEnabled ?? true;
    },

    validateTypeFields() {
        this.validateHost();
        this.validateUptimeCheckInterval();
        this.validatePacketCount();
        this.validateTimeoutSeconds();
        this.validatePacketLossThreshold();
    },

    validateHost() {
        this.errors.host = blankError(this.host, this.errorMessages.hostRequired);
    },

    validateUptimeCheckInterval() {
        this.errors.uptimeCheckInterval =
            rangeError(this.uptimeCheckInterval, 5, Infinity, this.errorMessages.uptimeCheckIntervalInvalid);
    },

    validatePacketCount() {
        this.errors.packetCount = rangeError(this.packetCount, 1, 10, this.errorMessages.packetCountInvalid);
    },

    validateTimeoutSeconds() {
        this.errors.timeoutSeconds = rangeError(this.timeoutSeconds, 1, 30, this.errorMessages.timeoutSecondsInvalid);
    },

    validatePacketLossThreshold() {
        this.errors.packetLossThreshold =
            rangeError(this.packetLossThreshold, 1, 100, this.errorMessages.packetLossThresholdInvalid);
    },

    typeRequestBody() {
        return {
            host: this.host,
            uptimeCheckInterval: this.uptimeCheckInterval,
            packetCount: this.packetCount,
            timeoutSeconds: this.timeoutSeconds,
            packetLossThreshold: this.packetLossThreshold,
            metricsHistoryEnabled: this.metricsHistoryEnabled,
        };
    },
});

const upsertTcpMonitorForm = (
    monitor,
    errorMessages,
    categorySelectId,
    isNameLocked,
    proxySelectId,
    configuredProxies,
    notConfiguredProxySuffix,
    globalIntegrationCount
) => ({
    ...monitorForm({
        api: tcpMonitorApi,
        pagePath: '/tcp-monitors',
        monitor,
        errorMessages,
        categorySelectId,
        isNameLocked,
        globalIntegrationCount,
    }),
    ...proxyField(proxySelectId, configuredProxies, notConfiguredProxySuffix),

    populateTypeFields(source) {
        this.host = source?.host || '';
        this.port = source?.port || '';
        this.uptimeCheckInterval = source?.uptimeCheckInterval || 60;
        this.timeoutMs = source?.timeoutMs || 5000;
        this.latencyThresholdMs = source?.latencyThresholdMs ?? '';
        this.metricsHistoryEnabled = source?.metricsHistoryEnabled ?? true;
        this.populateProxy(source);
    },

    validateTypeFields() {
        this.validateHost();
        this.validatePort();
        this.validateProxy();
        this.validateUptimeCheckInterval();
        this.validateTimeoutMs();
        this.validateLatencyThreshold();
    },

    validateHost() {
        this.errors.host = blankError(this.host, this.errorMessages.hostRequired);
    },

    validatePort() {
        this.errors.port = rangeError(this.port, 1, 65535, this.errorMessages.portInvalid);
    },

    validateUptimeCheckInterval() {
        this.errors.uptimeCheckInterval =
            rangeError(this.uptimeCheckInterval, 5, Infinity, this.errorMessages.uptimeCheckIntervalInvalid);
    },

    validateTimeoutMs() {
        this.errors.timeoutMs = rangeError(this.timeoutMs, 1, 30000, this.errorMessages.timeoutMsInvalid);
    },

    validateLatencyThreshold() {
        this.errors.latencyThresholdMs = isBlankNumber(this.latencyThresholdMs)
            ? null
            : rangeError(this.latencyThresholdMs, 1, Infinity, this.errorMessages.latencyThresholdInvalid);
    },

    typeRequestBody() {
        return {
            host: this.host,
            port: Number.parseInt(this.port),
            uptimeCheckInterval: this.uptimeCheckInterval,
            timeoutMs: this.timeoutMs,
            latencyThresholdMs: isBlankNumber(this.latencyThresholdMs) ? null : Number.parseInt(this.latencyThresholdMs),
            metricsHistoryEnabled: this.metricsHistoryEnabled,
            proxy: this.proxy || null,
        };
    },
});

const upsertDnsMonitorForm = (monitor, errorMessages, categorySelectId, isNameLocked, globalIntegrationCount) => ({
    ...monitorForm({
        api: dnsMonitorApi,
        pagePath: '/dns-monitors',
        monitor,
        errorMessages,
        categorySelectId,
        isNameLocked,
        globalIntegrationCount,
    }),

    populateTypeFields(source) {
        this.host = source?.host || '';
        this.resolverHost = source?.resolverHost ?? '';
        this.resolverPort = source?.resolverPort || 53;
        this.transport = source?.transport || 'UDP';
        this.recordMatchers = source?.recordMatchers ? JSON.parse(JSON.stringify(source.recordMatchers)) : [];
        this.expectedResponseCode = source?.expectedResponseCode || 'NOERROR';
        this.includeAllSections = source?.includeAllSections ?? false;
        this.driftDetectionEnabled = source?.driftDetectionEnabled ?? false;
        this.driftRecordTypes = source?.driftRecordTypes ? [...source.driftRecordTypes] : [];
        this.uptimeCheckInterval = source?.uptimeCheckInterval || 60;
        this.timeoutMs = source?.timeoutMs || 5000;
        this.latencyThresholdMs = source?.latencyThresholdMs ?? '';
        this.metricsHistoryEnabled = source?.metricsHistoryEnabled ?? true;
        this.newMatcherRecordType = 'A';
        this.newMatcherMatchType = 'CONTAINS';
        this.newMatcherValue = '';
        this.isMatcherAddable = false;
    },

    validateTypeFields() {
        this.validateHost();
        this.validateResolverPort();
        this.validateUptimeCheckInterval();
        this.validateTimeoutMs();
        this.validateLatencyThreshold();
        this.validateResponseCodeMatchers();
    },

    validateHost() {
        this.errors.host = blankError(this.host, this.errorMessages.hostRequired);
    },

    validateResolverPort() {
        this.errors.resolverPort = rangeError(this.resolverPort, 1, 65535, this.errorMessages.resolverPortInvalid);
    },

    validateUptimeCheckInterval() {
        this.errors.uptimeCheckInterval =
            rangeError(this.uptimeCheckInterval, 5, Infinity, this.errorMessages.uptimeCheckIntervalInvalid);
    },

    validateTimeoutMs() {
        this.errors.timeoutMs = rangeError(this.timeoutMs, 1, 30000, this.errorMessages.timeoutMsInvalid);
    },

    validateLatencyThreshold() {
        this.errors.latencyThresholdMs = isBlankNumber(this.latencyThresholdMs)
            ? null
            : rangeError(this.latencyThresholdMs, 1, Infinity, this.errorMessages.latencyThresholdInvalid);
    },

    isValidRegex(value) {
        try {
            new RegExp(value);
            return true;
        } catch (e) {
            return false;
        }
    },

    validateNewMatcher() {
        const value = (this.newMatcherValue || '').trim();
        const isRegexValid = this.newMatcherMatchType !== 'REGEX' || this.isValidRegex(value);
        this.errors.newMatcher = value !== '' && !isRegexValid ? this.errorMessages.recordMatcherInvalid : null;
        this.isMatcherAddable = value !== '' && isRegexValid;
    },

    validateResponseCodeMatchers() {
        const isConflicting = this.expectedResponseCode !== 'NOERROR' && this.recordMatchers.length > 0;
        this.errors.recordMatchers = isConflicting ? this.errorMessages.responseCodeMatchersConflict : null;
    },

    addMatcher() {
        this.validateNewMatcher();
        if (!this.isMatcherAddable) return;
        const candidate = {
            recordType: this.newMatcherRecordType,
            matchType: this.newMatcherMatchType,
            value: this.newMatcherValue.trim(),
        };
        // An identical matcher would only be evaluated twice, so adding it again is a no-op (the server dedupes
        // the list as well, which would otherwise make the saved monitor differ from what the form shows)
        const isDuplicate = this.recordMatchers.some(matcher =>
            matcher.recordType === candidate.recordType &&
            matcher.matchType === candidate.matchType &&
            matcher.value === candidate.value
        );
        if (!isDuplicate) {
            this.recordMatchers.push(candidate);
        }
        this.newMatcherValue = '';
        this.isMatcherAddable = false;
        this.validateResponseCodeMatchers();
    },

    removeMatcher(index) {
        this.recordMatchers.splice(index, 1);
        this.validateResponseCodeMatchers();
    },

    typeRequestBody() {
        return {
            host: this.host,
            resolverHost: this.resolverHost === '' || this.resolverHost == null ? null : this.resolverHost,
            resolverPort: Number.parseInt(this.resolverPort),
            transport: this.transport,
            recordMatchers: this.recordMatchers,
            expectedResponseCode: this.expectedResponseCode,
            includeAllSections: this.includeAllSections,
            driftDetectionEnabled: this.driftDetectionEnabled,
            driftRecordTypes: this.driftRecordTypes,
            uptimeCheckInterval: this.uptimeCheckInterval,
            timeoutMs: this.timeoutMs,
            latencyThresholdMs: isBlankNumber(this.latencyThresholdMs) ? null : Number.parseInt(this.latencyThresholdMs),
            metricsHistoryEnabled: this.metricsHistoryEnabled,
        };
    },
});

/*
 The Docker monitor form. Its two type specific fields are selects rather than free text: the host can only come
 from the YAML config, and the container is offered by the daemon. Both still keep a value that is no longer on
 offer, because a host can be removed from the config and a container can be gone from the daemon, and neither
 should be silently rewritten by an edit that does not touch the field.
*/
const upsertDockerMonitorForm = (
    monitor,
    errorMessages,
    categorySelectId,
    isNameLocked,
    hostSelectId,
    containerSelectId,
    configuredDockerHosts,
    notConfiguredHostSuffix,
    globalIntegrationCount,
) => ({
    ...monitorForm({
        api: dockerMonitorApi,
        pagePath: '/docker-monitors',
        monitor,
        errorMessages,
        categorySelectId,
        isNameLocked,
        globalIntegrationCount,
        // Mirrors DockerMonitorDefaults.IGNORE_CONNECTIVITY_CHECK: a container reached over a local socket does
        // not care whether Kuvasz itself has internet
        defaultIgnoreConnectivityCheck: true,
    }),

    configuredDockerHosts: configuredDockerHosts || [],
    containerLoadFailed: false,
    isModalOpen: false,
    storedDockerHost: '',
    storedContainer: '',

    populateTypeFields(source) {
        this.dockerHost = source?.dockerHost || '';
        this.container = source?.container || '';
        this.uptimeCheckInterval = source?.uptimeCheckInterval || 60;
        this.timeoutMs = source?.timeoutMs || 5000;
        this.metricsHistoryEnabled = source?.metricsHistoryEnabled ?? false;
        this.restartAlertEnabled = source?.restartAlertEnabled ?? false;
        this.containerLoadFailed = false;

        /*
         The list page edits every monitor through one shared modal, so a dangling host or a container the daemon
         no longer reports has to be re-offered on each populate, not only when the page was rendered for it.
        */
        /*
         Captured before the reset: clearing the widget is what re-binds it to Alpine, so reading the values back
         out of `this` afterwards would be reading whatever the clear left behind.
        */
        const host = this.dockerHost;
        const container = this.container;
        resetTomSelectState(hostSelectId, (ts) => {
            this.configuredDockerHosts.forEach(configured => ts.addOption({value: configured, text: configured}));
            if (host) {
                ts.addOption({
                    value: host,
                    text: this.configuredDockerHosts.includes(host) ? host : `${host} ${notConfiguredHostSuffix}`,
                });
                ts.addItem(host, true);
            }
        });
        resetTomSelectState(containerSelectId, (ts) => {
            if (container) {
                ts.addOption({value: container, text: container});
                ts.addItem(container, true);
            }
        });
        this.dockerHost = host;
        this.container = container;
        this.storedDockerHost = host;
        this.storedContainer = container;
        // A list row is loaded into a modal that is already open, while a closing modal must not list anything
        if (this.isModalOpen) {
            this.loadContainers();
        }
    },

    /*
     The containers are listed when the modal opens, not when it's rendered: every details page renders this form,
     and asking the daemon on each page view would cost a request nobody may need.
    */
    watchModal() {
        const modal = document.getElementById(containerSelectId)?.closest('.modal');
        if (!modal) {
            return;
        }
        modal.addEventListener('show.bs.modal', () => {
            this.isModalOpen = true;
            this.loadContainers();
        });
        // Not hidden.bs.modal: the reset that follows the close has to see the modal as closed already
        modal.addEventListener('hide.bs.modal', () => this.isModalOpen = false);
    },

    /*
     Best effort: an unreachable daemon, or a socket proxy that does not allow the listing, leaves the operator
     typing the container name instead of picking it. It must never block the form.
    */
    async loadContainers() {
        const host = this.dockerHost;
        const select = document.getElementById(containerSelectId);
        const tomSelect = select?.tomselect;
        if (!host || !tomSelect) {
            return;
        }
        // Mirrors TomSelect's own load(), so a search typed meanwhile shows the loading template, not the empty one
        tomSelect.loading++;
        tomSelect.wrapper.classList.add(tomSelect.settings.loadingClass);
        const listing = await fetchDockerContainers(host);
        tomSelect.loading = Math.max(tomSelect.loading - 1, 0);
        if (!tomSelect.loading) {
            tomSelect.wrapper.classList.remove(tomSelect.settings.loadingClass);
        }
        // A slow listing of a host that is not selected anymore must not overwrite the current host's containers
        if (this.dockerHost !== host) {
            tomSelect.refreshOptions(false);
            return;
        }
        this.containerLoadFailed = !listing.available;
        // The current value stays on offer whatever the daemon says about it
        const keptValue = this.container;
        tomSelect.clearOptions();
        listing.containers.forEach(container => {
            tomSelect.addOption({value: container.name, text: container.name, image: container.image, state: container.state});
        });
        if (keptValue) {
            // addOption() replaces an existing option, which would strip the listed one of its details
            if (!tomSelect.options[keptValue]) {
                tomSelect.addOption({value: keptValue, text: keptValue});
            }
            tomSelect.addItem(keptValue, true);
            // clearOptions() drops the selection silently, so Alpine has to be told it is still there
            this.container = keptValue;
        }
        tomSelect.refreshOptions(false);
    },

    onDockerHostChanged() {
        this.validateDockerHost();
        // A container only exists on its own host, so switching back to the monitor's host restores the monitor's one
        const container = this.dockerHost === this.storedDockerHost ? this.storedContainer : '';
        if (container !== this.container) {
            document.getElementById(containerSelectId)?.tomselect?.clear(true);
            this.container = container;
        }
        this.loadContainers();
    },

    validateTypeFields() {
        this.validateDockerHost();
        this.validateContainer();
        this.validateUptimeCheckInterval();
        this.validateTimeoutMs();
    },

    validateDockerHost() {
        // Only an existing monitor may keep a host that was removed from the config since, a clone of it may not
        const isDangling = this.dockerHost && !this.isUpdate && !this.configuredDockerHosts.includes(this.dockerHost);
        this.errors.dockerHost = isDangling
            ? this.errorMessages.dockerHostNotConfigured
            : blankError(this.dockerHost, this.errorMessages.dockerHostRequired);
    },

    validateContainer() {
        this.errors.container = blankError(this.container, this.errorMessages.containerRequired);
    },

    validateUptimeCheckInterval() {
        this.errors.uptimeCheckInterval =
            rangeError(this.uptimeCheckInterval, 5, Infinity, this.errorMessages.uptimeCheckIntervalInvalid);
    },

    validateTimeoutMs() {
        this.errors.timeoutMs = rangeError(this.timeoutMs, 1, 30000, this.errorMessages.timeoutMsInvalid);
    },

    typeRequestBody() {
        return {
            dockerHost: this.dockerHost,
            container: this.container,
            uptimeCheckInterval: this.uptimeCheckInterval,
            timeoutMs: this.timeoutMs,
            metricsHistoryEnabled: this.metricsHistoryEnabled,
            restartAlertEnabled: this.restartAlertEnabled,
        };
    },
});

const upsertStatusPageForm = (
    statusPage,
    errorMessages,
    monitorSelectId,
    categorySelectId,
    defaultThemeBase = null,
) => ({
    ...upsertForm({
        api: statusPageApi,
        entity: statusPage,
        errorMessages,
        pagePath: '/status-pages',
        entityLabel: 'status page',
    }),
    /*
     The persisted monitors and categories have to be in the DOM as options before TomSelect takes the selects over,
     because the rest of them only arrives when the fetch resolves. Never reassigned, so they cannot loop with x-model.
    */
    initialMonitors: statusPage?.monitors || [],
    initialCategories: statusPage?.categories || [],
    imagePreviewState: {},

    resetState() {
        this.discardEntityLoad();
        this.setEditTarget(statusPage || null, null);
        this.populateFrom(statusPage || null);
    },

    populateFrom(source) {
        this.title = source?.title || '';
        this.slug = source?.slug || '';
        this.customLogoUrl = source?.customLogoUrl || null;
        this.customFaviconUrl = source?.customFaviconUrl || null;
        this.selectedMonitors = source?.monitors || [];
        this.selectedCategories = source?.categories || [];
        this.displayCategories = source?.displayCategories ?? true;
        // A new page starts with the default palette
        this.themeBase = source?.themeBase || defaultThemeBase;
        this.public = source?.public ?? false;
        this.errors = {};
        this.formError = null;

        resetMultiSelect(monitorSelectId, this.selectedMonitors);
        resetMultiSelect(categorySelectId, this.selectedCategories);
    },

    validate() {
        this.errors = {};
        this.formError = null;
        this.validateTitle();
        this.validateSlug();
    },

    validateTitle() {
        this.errors.title = this.title ? null : this.errorMessages.titleRequired;
    },

    validateSlug() {
        if (!this.slug) {
            this.errors.slug = this.errorMessages.slugRequired;
        } else {
            this.errors.slug = isValidSlug(this.slug) ? null : this.errorMessages.slugInvalid;
        }
    },

    handleConflict() {
        this.errors.slug = this.errorMessages.slugAlreadyExists;
    },

    buildRequestBody() {
        return {
            title: this.title,
            slug: this.slug,
            customLogoUrl: this.customLogoUrl,
            customFaviconUrl: this.customFaviconUrl,
            monitors: this.selectedMonitors,
            categories: this.selectedCategories,
            displayCategories: this.displayCategories,
            themeBase: this.themeBase,
            public: this.public,
        };
    },
});

const integrationListItem = (integrationId) => {
    return {
        integrationId: integrationId,
        wasTestRequestExecuted: false,
        isTestRequestLoading: false,
        testRequestError: null,

        async sendTestRequest() {
            if (this.isTestRequestLoading || this.wasTestRequestExecuted) return; // Prevent multiple clicks
            this.isTestRequestLoading = true;
            const encodedIntegrationId = encodeURIComponent(this.integrationId);
            const response = await fetch('/api/v2/integrations/' + encodedIntegrationId + '/test', {
                method: 'POST',
                headers: jsonContentHeaders
            })
            if (response.ok) {
                const data = await response.json();
                if (data.success) {
                    this.testRequestError = null;
                    showToast(this.integrationId, data.message, 'status-green', true);
                } else {
                    this.testRequestError = data.message || 'Unknown error';
                    showToast(this.integrationId, this.testRequestError, 'status-red', false);
                }
                this.wasTestRequestExecuted = true;
                this.isTestRequestLoading = false;
            } else {
                this.wasTestRequestExecuted = false;
                this.isTestRequestLoading = false;
                console.error('Error sending test request:', response.statusText);
                alert('An error occurred during sending a test request, refer to the console logs for the details.');
            }
        }
    }
};

// TomSelect helpers & renderers

/*
 Resetting the TomSelect component, otherwise the state of the select won't be cleared
 Without this, the previously selected values will remain in the select box, and also in alpine's state,
 because TomSelect re-initializes the select element, which then will be bound to alpine, and we're in a
 loop then.
*/
const resetTomSelectState = (elementId, afterReset = (tomSelectInstance) => {
}) => {
    const monitorSelect = document.getElementById(elementId);
    monitorSelect?.tomselect?.clear(true);
    if (monitorSelect?.tomselect instanceof TomSelect) {
        afterReset(monitorSelect.tomselect);
    }
};

// Fails open with an empty list, because the options of a select must not block the form
const fetchSelectOptions = async (url, label) => {
    try {
        const response = await fetch(url);
        return response.ok ? await response.json() : [];
    } catch (error) {
        console.error(`Error fetching the ${label}:`, error);
        return [];
    }
};

/*
 Loads every category the instance knows about: the ones in use by a monitor, plus the ones that are only referenced
 by a status page or a maintenance window. The selects take a brand new category anyway, so an unreachable endpoint
 only means that the existing ones are not offered.
*/
const fetchCategories = () => fetchSelectOptions('/api/internal/categories', 'categories');

// The type and the name of every monitor, as "type:name", the same way as the forms send them
const fetchMonitors = () => fetchSelectOptions('/api/internal/monitors', 'monitors');

// A select shows this many options at most, the rest are found by typing, because the search covers all of them
const MAX_SHOWN_SELECT_OPTIONS = 100;

/*
 Tells that the dropdown doesn't show every match, so the list doesn't look cut off. It's updated after every refresh
 of the options, i.e. on opening the dropdown, typing and picking an option.
*/
const addSearchHint = (tomSelect, hint) => {
    const hintElement = document.createElement('div');
    hintElement.className = 'text-secondary small px-3 py-2 border-top';
    hintElement.dataset.testid = 'select-search-hint';
    hintElement.textContent = hint;
    hintElement.hidden = true;
    tomSelect.dropdown.append(hintElement);
    tomSelect.hook('after', 'refreshOptions', () => {
        hintElement.hidden = (tomSelect.currentResults?.items.length ?? 0) <= tomSelect.settings.maxOptions;
    });
};

// The "add a brand new one" row of a category select, shared by the single and the multi value variants
const categoryCreateRenderer = (addLabel) => ({
    option_create: (data, escape) => `<div class="create">${escape(addLabel)}: <strong>${escape(data.input)}</strong></div>`
});

/*
 The options are loaded when the modal opens, not when it's rendered. The dashboard renders the create modal of every
 monitor type at once, and a form nobody opens shouldn't cost a request.
*/
const loadOptionsOnModalOpen = (tomSelect, fetchOptions) => {
    const loadOptions = () => fetchOptions().then(values => {
        // Already known options are ignored by TomSelect, so re-opening the modal just picks up the new ones
        tomSelect.addOptions(values.map(value => ({value, text: value})));
        // A field opened before the categories arrived would not offer them until it's reopened. Only the focused
        // one is refreshed, because the refresh opens the dropdown, which would take the focus from another field.
        if (tomSelect.isFocused) {
            tomSelect.refreshOptions();
        }
    });
    const modal = tomSelect.input.closest('.modal');
    if (modal) {
        modal.addEventListener('show.bs.modal', loadOptions);
    } else {
        loadOptions();
    }
};

const loadCategoryOptions = (tomSelect) => loadOptionsOnModalOpen(tomSelect, fetchCategories);

const loadMonitorOptions = (tomSelect) => loadOptionsOnModalOpen(tomSelect, fetchMonitors);

/*
 Loads the containers of a host. A listing that could not be produced at all comes back with `available: false`,
 which the form shows as a hint, as opposed to an available but empty listing, which is a host that genuinely runs
 nothing.
*/
const fetchDockerContainers = async (dockerHost) => {
    const unavailable = {available: false, containers: []};
    try {
        const response = await fetch(`/api/internal/docker-hosts/${encodeURIComponent(dockerHost)}/containers`);
        return response.ok ? await response.json() : unavailable;
    } catch (error) {
        console.error('Error fetching the containers of the Docker host:', error);
        return unavailable;
    }
};

/*
 The Docker host select. Its options are the configured hosts, which only the YAML config can define, so there is
 nothing to create here: a typo would be a monitor that can never come up.
*/
const initDockerHostSelect = (selector) => {
    new TomSelect(selector, {
        create: false,
        persist: false,
        maxItems: 1,
    });
};

const dockerContainerStateBadgeClass = (state) => {
    switch (state) {
        case 'running':
            return 'bg-green-lt text-green-lt-fg';
        case 'paused':
        case 'restarting':
            return 'bg-orange-lt text-orange-lt-fg';
        case 'exited':
        case 'dead':
            return 'bg-red-lt text-red-lt-fg';
        default:
            return 'bg-secondary-lt text-secondary-lt-fg';
    }
};

// Only the opened dropdown shows the details, the selected item keeps the default rendering of the bare name
const renderDockerContainerOption = (data, escape) => {
    const state = data.state
        ? `<span class="badge ms-2 ${dockerContainerStateBadgeClass(data.state)}">${escape(data.state)}</span>`
        : '';
    const image = data.image ? `<div class="text-secondary small">${escape(data.image)}</div>` : '';
    return `<div><div>${escape(data.text)}${state}</div>${image}</div>`;
};

/*
 The proxy select of the HTTP and the TCP monitors. Its options are the configured proxies, which only the YAML config
 can define, so nothing can be created here, and clearing it means a direct connection.
*/
const initProxySelect = (selector) => {
    new TomSelect(selector, {
        create: false,
        persist: false,
        maxItems: 1,
        plugins: ['clear_button'],
    });
};

/*
 The container select. Unlike the host it does accept a typed in value, because the listing is best effort and a
 container may simply not exist yet when the monitor is set up.
*/
const initDockerContainerSelect = (selector, loadingLabel, noResultsLabel, searchHint) => {
    const tomSelect = new TomSelect(selector, {
        create: true,
        persist: false,
        maxItems: 1,
        maxOptions: MAX_SHOWN_SELECT_OPTIONS,
        plugins: ['clear_button'],
        loadingClass: 'loading',
        render: {
            option: renderDockerContainerOption,
            option_create: (data, escape) => `<div class="create"><strong>${escape(data.input)}</strong></div>`,
            loading: () => `<div class="no-results">${loadingLabel}</div>`,
            no_results: () => `<div class="no-results">${noResultsLabel}</div>`,
        },
    });
    addSearchHint(tomSelect, searchHint);
};

/*
 The single value category select of the monitor forms: it offers the already existing categories with an
 autocomplete, but a brand new one can be typed in as well.
*/
const initCategorySelect = (selector, addLabel, searchHint) => {
    const tomSelect = new TomSelect(selector, {
        create: true,
        persist: false,
        maxItems: 1,
        maxOptions: MAX_SHOWN_SELECT_OPTIONS,
        plugins: ['clear_button'],
        render: categoryCreateRenderer(addLabel)
    });
    addSearchHint(tomSelect, searchHint);
    loadCategoryOptions(tomSelect);
};

/*
 The multi value category select of the status page and maintenance window forms, where the categories select the
 covered monitors in addition to the ones picked explicitly. A category that is not in use by any monitor yet is
 accepted here too, it simply covers nothing until a monitor is tagged with it.
*/
const initCategoryMultiSelect = (selector, addLabel, searchHint) => {
    const tomSelect = new TomSelect(selector, {
        create: true,
        persist: false,
        maxOptions: MAX_SHOWN_SELECT_OPTIONS,
        plugins: ['clear_button', 'remove_button'],
        render: categoryCreateRenderer(addLabel),
        onItemAdd: function () {
            this.setTextboxValue('');
        }
    });
    addSearchHint(tomSelect, searchHint);
    loadCategoryOptions(tomSelect);
};

// The monitor select of the status page and maintenance window forms, offering every monitor
const initMonitorMultiSelect = (selector, searchHint) => {
    const tomSelect = new TomSelect(selector, {
        maxOptions: MAX_SHOWN_SELECT_OPTIONS,
        plugins: ['clear_button', 'remove_button'],
        render: {
            option: renderMonitorOption,
            item: renderMonitorOption,
        },
        onItemAdd: function () {
            this.setTextboxValue('');
        }
    });
    addSearchHint(tomSelect, searchHint);
    loadMonitorOptions(tomSelect);
};

/*
 Restores the category of the form after a reset (edit, clone). The option itself has to be re-added, because a
 category that isn't persisted yet is dropped by TomSelect as soon as the selection is cleared (persist: false).
*/
const resetCategorySelect = (elementId, category) => {
    resetTomSelectState(elementId, (ts) => {
        if (category) {
            ts.addOption({value: category, text: category});
            ts.setValue(category, true);
        }
    });
};

/*
 Restores the values of a multi value select after a reset (edit, clone). The options have to be re-added, because
 the ones the endpoint does not offer (yet), e.g. a new category, are dropped by TomSelect as soon as the selection
 is cleared, and the edited entity may arrive before the options do.
*/
const resetMultiSelect = (elementId, values) => {
    resetTomSelectState(elementId, (ts) => {
        (values || []).forEach(value => {
            ts.addOption({value, text: value});
            ts.addItem(value, true);
        });
    });
};

const renderMonitorOption = (data, escape) => {
    const parts = splitWithLimit(data.value, ':', 2);
    const type = parts[0];
    const name = parts[1];
    const badgeColor = type === 'http' ? 'bg-blue-lt text-blue-lt-fg' : type === 'push' ? 'bg-red-lt text-red-lt-fg' : type === 'icmp' ? 'bg-orange-lt text-orange-lt-fg' : type === 'tcp' ? 'bg-purple-lt text-purple-lt-fg' : type === 'dns' ? 'bg-cyan-lt text-cyan-lt-fg' : type === 'docker' ? 'bg-teal-lt text-teal-lt-fg' : '';
    return `<div><span class="badge me-2 ${badgeColor}">${escape(type.toUpperCase())}</span>${escape(name)}</div>`;
};

const renderStatusCodeOption = (data, escape) => {
    const statusClass = statusCodeToBadgeClass(data.value);
    return `<div><span class="status-dot ${statusClass} me-2"></span>${escape(data.text)}</div>`;
};

const renderStatusCodeItem = (data, escape) => {
    const statusClass = statusCodeToBadgeClass(data.value);
    return `<div><span class="status-dot ${statusClass} me-2"></span>${escape(data.value)}</div>`;
};

// Shared Alpine component for every YAML import modal
const importForm = (config) => {
    return {
        file: null,
        dryRun: true,
        isRequestLoading: false,
        error: null,
        result: null,
        importCompleted: false,
        errors: {},
        labels: config.labels || {},

        resetState() {
            this.file = null;
            this.dryRun = true;
            this.isRequestLoading = false;
            this.error = null;
            this.result = null;
            this.importCompleted = false;
            this.errors = {};
            const fileInput = document.getElementById(config.fileInputId);
            if (fileInput) {
                fileInput.value = '';
            }
        },

        handleFileChange(event) {
            this.file = event.target.files[0] || null;
            this.errors = {};
            this.error = null;
        },

        get submitButtonLabel() {
            return this.dryRun ? this.labels.previewButton : this.labels.importButton;
        },

        // Flat single-entity result
        formatResult(result) {
            return result.receivedCnt + ' ' + this.labels.countReceivedLabel + ' / ' +
                result.imported.length + ' ' + this.labels.countImportedLabel + ' / ' +
                result.deleted.length + ' ' + this.labels.countDeletedLabel;
        },

        // Per-monitor-type result (monitors)
        formatTypeResult(typeResult) {
            let typeLabel;
            switch (typeResult.monitorType) {
                case 'HTTP_SSL':
                    typeLabel = this.labels.typeHttpLabel;
                    break;
                case 'PUSH':
                    typeLabel = this.labels.typePushLabel;
                    break;
                case 'ICMP':
                    typeLabel = this.labels.typeIcmpLabel;
                    break;
                case 'TCP':
                    typeLabel = this.labels.typeTcpLabel;
                    break;
                case 'DNS':
                    typeLabel = this.labels.typeDnsLabel;
                    break;
                case 'DOCKER':
                    typeLabel = this.labels.typeDockerLabel;
                    break;
                default:
                    typeLabel = typeResult.monitorType;
            }
            return typeLabel + ': ' +
                typeResult.receivedCnt + ' ' + this.labels.countReceivedLabel + ' / ' +
                typeResult.imported.length + ' ' + this.labels.countImportedLabel + ' / ' +
                typeResult.deleted.length + ' ' + this.labels.countDeletedLabel;
        },

        async submitForm() {
            this.errors = {};

            if (!this.file) {
                this.errors.file = this.labels.fileRequired;
                return;
            }

            this.isRequestLoading = true;
            this.error = null;
            this.result = null;

            const formData = new FormData();
            formData.append('file', this.file);

            try {
                const response = await fetch(config.endpoint + '?dryRun=' + this.dryRun, {
                    method: 'POST',
                    body: formData
                });

                const data = await response.json();

                if (response.ok) {
                    this.result = data;
                    if (!this.dryRun) {
                        this.importCompleted = true;
                    }
                } else {
                    this.error = data.message || this.labels.importFailed;
                }
            } catch (err) {
                console.error('Import failed:', err);
                this.error = this.labels.importFailed;
            } finally {
                this.isRequestLoading = false;
            }
        }
    };
};

const monitorImportForm = (labels) => importForm({
    labels: labels,
    endpoint: '/api/v2/monitors/import/yaml',
    fileInputId: 'monitor-import-file-input',
});

const statusPageImportForm = (labels) => importForm({
    labels: labels,
    endpoint: '/api/v2/status-pages/import/yaml',
    fileInputId: 'status-page-import-file-input',
});

const maintenanceWindowImportForm = (labels) => importForm({
    labels: labels,
    endpoint: '/api/v2/maintenance-windows/import/yaml',
    fileInputId: 'maintenance-window-import-file-input',
});

// ---------------------------------------------------------------------------
// Maintenance windows
// ---------------------------------------------------------------------------

const MAINTENANCE_WINDOW_TYPES = {MANUAL: 'MANUAL', CRON: 'CRON', SINGLE: 'SINGLE'};

// Matches a positive ISO-8601 duration (weeks/days/time components), e.g. PT1H30M, P1DT2H, PT45S
const isoDurationRegex = /^P(?:(\d+)W)?(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?)?$/;

const isValidIsoDuration = (value) => {
    if (!value || !isoDurationRegex.test(value)) return false;
    const numbers = value.match(/\d+(?:\.\d+)?/g);
    return !!numbers && numbers.some(n => Number.parseFloat(n) > 0);
};

// The milliseconds of the week, day, hour, minute and second components, in the order of isoDurationRegex's groups
const ISO_DURATION_COMPONENT_MILLIS = [7 * 24 * 60 * 60 * 1000, 24 * 60 * 60 * 1000, 60 * 60 * 1000, 60 * 1000, 1000];

const isoDurationToMillis = (value) => value.match(isoDurationRegex)
    .slice(1)
    .reduce((millis, amount, index) => millis + Number.parseFloat(amount ?? 0) * ISO_DURATION_COMPONENT_MILLIS[index], 0);

// Validates a cron expression server-side against Micronaut's CronExpression parser (the single source of truth).
// Returns true when valid and false on a 400; network/other errors fail open so the authoritative submit can decide.
const isValidCronExpression = async (value) => {
    try {
        const response = await fetch('/api/internal/validation/cron?value=' + encodeURIComponent(value));
        return response.status !== 400;
    } catch (error) {
        console.error('Error validating cron expression:', error);
        return true;
    }
};

// Formats a Date as YYYY-MM-DD, in the browser's local time
const toIsoDate = (date) =>
    `${date.getFullYear()}-${padToTwoDigits(date.getMonth() + 1)}-${padToTwoDigits(date.getDate())}`;

// Converts an ISO timestamp into a local YYYY-MM-DDTHH:mm value (in the browser's local time), with the seconds too
// (YYYY-MM-DDTHH:mm:ss) if it has any
const toDateTimeLocalValue = (isoString) => {
    if (!isoString) return '';
    const date = new Date(isoString);
    if (Number.isNaN(date.getTime())) return '';
    const seconds = date.getSeconds() ? `:${padToTwoDigits(date.getSeconds())}` : '';
    return `${toIsoDate(date)}T${padToTwoDigits(date.getHours())}:${padToTwoDigits(date.getMinutes())}${seconds}`;
};

// Tabler's datepicker attaches its popup to the body, positioned in page coordinates, so in a modal (which scrolls on
// its own) it would detach from its input. It's moved into the modal instead, with its position translated into the
// coordinates of the modal, so it scrolls together with the input, and it's inside the focus trap of the modal as well.
// The translated position is remembered, so a popup that hasn't been repositioned since then is left as it is
const anchorPopupToModal = (input, popup) => {
    const modal = input.closest('.modal');
    if (!modal) return;
    if (popup.parentElement !== modal) modal.append(popup);
    if (popup.style.top === popup.dataset.anchoredTop && popup.style.left === popup.dataset.anchoredLeft) return;
    const {top, left} = modal.getBoundingClientRect();
    popup.style.top = `${Number.parseFloat(popup.style.top) - window.scrollY - top + modal.scrollTop}px`;
    popup.style.left = `${Number.parseFloat(popup.style.left) - window.scrollX - left + modal.scrollLeft}px`;
    popup.dataset.anchoredTop = popup.style.top;
    popup.dataset.anchoredLeft = popup.style.left;
};

// Checks that the value is an existing calendar day in the YYYY-MM-DD format
const isValidIsoDate = (value) => {
    if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
    const [year, month, day] = value.split('-').map(Number);
    return toIsoDate(new Date(year, month - 1, day)) === value;
};

// Checks that the value is a time of the day in the 24-hour HH:mm format, optionally with seconds (HH:mm:ss)
const isValidTime = (value) => typeof value === 'string' && /^([01]\d|2[0-3]):[0-5]\d(:[0-5]\d)?$/.test(value);

// The time picker of the calendar only knows hours and minutes, so it gets a valid time without its seconds
const toCalendarTime = (time) => time.slice(0, 'HH:mm'.length);

// The ':ss' part of a valid time, or nothing
const secondsSuffixOf = (time) => isValidTime(time) ? time.slice('HH:mm'.length) : '';

// The value of a dateTimePickerField is shown (and can be typed in) as YYYY-MM-DD HH:mm, or YYYY-MM-DD HH:mm:ss
const formatDateTimeValue = (date, time) => [date, time].filter(Boolean).join(' ');

const parseDateTimeValue = (value) => {
    const [date = '', time = ''] = (value || '').trim().split(/[\sT]+/);
    return {date, time};
};

const resolveMaintenanceWindowType = (window) => {
    if (!window) return MAINTENANCE_WINDOW_TYPES.MANUAL;
    if (window.cron) return MAINTENANCE_WINDOW_TYPES.CRON;
    if (window.start) return MAINTENANCE_WINDOW_TYPES.SINGLE;
    return MAINTENANCE_WINDOW_TYPES.MANUAL;
};

const refreshMaintenanceWindowList = () => {
    sendHtmxEvent('#maintenance-window-list', 'refresh-maintenance-window-list');
};

const refreshMaintenanceWindowDetailStatus = () => {
    sendHtmxEvent('#maintenance-window-detail-heading', 'refresh-maintenance-window-detail-status');
};

const maintenanceWindowListItem = (maintenanceWindowId, isMaintenanceWindowEnabled, clonedFields, editTitle) => ({
    maintenanceWindowId,
    isMaintenanceWindowEnabled,
    clonedFields,
    editTitle,
    isRequestLoading: false,
    cloneMaintenanceWindow() {
        this.$dispatch('clone-maintenance-window', {id: this.maintenanceWindowId, fields: this.clonedFields});
    },
    editMaintenanceWindow() {
        this.$dispatch('edit-maintenance-window', {id: this.maintenanceWindowId, title: this.editTitle});
    },
    toggleMaintenanceWindow() {
        maintenanceWindowApi.patch(
            this.maintenanceWindowId,
            {enabled: !this.isMaintenanceWindowEnabled},
            () => this.isRequestLoading = true,
            () => refreshMaintenanceWindowList(),
            () => this.isRequestLoading = false
        );
    }
});

const maintenanceWindowDetails = (maintenanceWindowId, isMaintenanceWindowEnabled) => ({
    maintenanceWindowId,
    isMaintenanceWindowEnabled,
    isRequestLoading: false,
    toggleMaintenanceWindow() {
        maintenanceWindowApi.patch(
            this.maintenanceWindowId,
            {enabled: !this.isMaintenanceWindowEnabled},
            () => this.isRequestLoading = true,
            () => {
                this.isRequestLoading = false;
                this.isMaintenanceWindowEnabled = !this.isMaintenanceWindowEnabled;
                refreshMaintenanceWindowDetailStatus();
            },
            () => this.isRequestLoading = false
        );
    },
});

// The defaults of Vanilla Calendar Pro, which mean no limit for the days that can be picked
const CALENDAR_FIRST_DAY = '1970-01-01';
const CALENDAR_LAST_DAY = '2470-12-31';

/**
 * A date and a time picked with Tabler's datepicker, extended with the time picker of the underlying Vanilla Calendar
 * Pro, and shown (and typed in) as YYYY-MM-DD HH:mm, optionally with seconds. The time picker can't select seconds,
 * so they can only be typed (or loaded), and they are kept while the hours and the minutes are picked. Spread into the x-data of a form, which validates the picked value
 * in its own validateDateTime(), e.g. as a required or an optional field.
 */
const dateTimePickerField = () => ({
    pickedDate: '',
    pickedTime: '',
    loadedDateTime: null,

    // Loads an ISO-8601 timestamp (or nothing) into the picker, in the local time zone
    setPickedDateTime(isoValue) {
        [this.pickedDate, this.pickedTime = ''] = toDateTimeLocalValue(isoValue).split('T');
        this.loadedDateTime = {iso: isoValue, date: this.pickedDate, time: this.pickedTime};
    },

    // The picked value as an ISO-8601 timestamp, or null if nothing (valid) is picked. The picker doesn't show the
    // fractions of a second, so a loaded value that hasn't been changed is returned as it was, keeping them
    pickedDateTimeAsIso() {
        if (!isValidIsoDate(this.pickedDate) || !isValidTime(this.pickedTime)) return null;
        const loaded = this.loadedDateTime;
        if (loaded?.iso && loaded.date === this.pickedDate && loaded.time === this.pickedTime) return loaded.iso;
        return new Date(`${this.pickedDate}T${this.pickedTime}`).toISOString();
    },

    // Applies what was typed into the input
    onDateTimeTyped(value) {
        const {date, time} = parseDateTimeValue(value);
        this.pickedDate = date;
        this.pickedTime = time;
        this.validateDateTime();
    },

    // The picker and the model are kept in sync in both directions: a picked day or time lands in the model, and a
    // typed (or loaded) one is selected in the calendar. The optional dayLimitsOf returns the first and the last day
    // (YYYY-MM-DD, or undefined for no limit) that can be picked, and it's watched, so the limits follow its values
    initDateTimePicker(element, dayLimitsOf = null) {
        const datepicker = new tabler.Datepicker(element, {
            // Tabler writes the input when a day is picked, which has to show the time as well
            dateFormat: (date) => formatDateTimeValue(toIsoDate(date), this.pickedTime),
            // Opens above the input when there isn't enough room below it
            placement: 'auto',
            vcpOptions: {
                selectionTimeMode: 24,
                ...(isValidTime(this.pickedTime) ? {selectedTime: toCalendarTime(this.pickedTime)} : {}),
                onChangeTime: (calendar) => {
                    this.pickedTime = calendar.context.selectedTime + secondsSuffixOf(this.pickedTime);
                    this.validateDateTime();
                },
            },
        });
        const anchorPopup = () => anchorPopupToModal(element, datepicker.calendar.context.mainElement);
        // Tabler closes the popup right after a day is picked, before the time could be adjusted
        let isDayJustPicked = false;
        element.addEventListener('hide.bs.datepicker', (event) => {
            if (isDayJustPicked) {
                isDayJustPicked = false;
                event.preventDefault();
                // Tabler reopens the popup in page coordinates right after this, without triggering 'shown'
                queueMicrotask(anchorPopup);
            }
        });
        let isPopupShown = false;
        element.addEventListener('shown.bs.datepicker', () => {
            isPopupShown = true;
            anchorPopup();
        });
        element.addEventListener('hidden.bs.datepicker', () => isPopupShown = false);
        // The calendar and Tabler reposition the popup in page coordinates when the window is resized (e.g. by an
        // on-screen keyboard), so it's anchored again once they're done. Until the popup is first shown, the calendar's main
        // element is the input itself, which must be left in place
        window.addEventListener('resize', () => requestAnimationFrame(() => {
            if (isPopupShown) anchorPopup();
        }));
        element.addEventListener('change.bs.datepicker', (event) => {
            // Tabler reports a typed YYYY-MM-DD (or a cleared input) too, with the input's native change event, after
            // writing the input with the time of the model. What was typed is restored instead, and it's applied by
            // the input's own change handler, like any other typed value (e.g. a day without a time stays invalid)
            if (event.event?.type === 'change') {
                element.value = event.dates[0] ?? '';
                return;
            }
            isDayJustPicked = event.dates.length > 0;
            this.pickedDate = event.dates[0] || '';
            // The time picker always shows a time, which is taken over unless one was set already
            this.pickedTime = this.pickedTime || datepicker.calendar.context.selectedTime;
            this.validateDateTime();
        });
        const selectPickedDate = (value) => {
            const selectedDates = isValidIsoDate(value) ? [value] : [];
            if (selectedDates[0] !== datepicker.getSelectedDates()[0]) {
                datepicker.setSelectedDates(selectedDates);
                // Tabler writes the input with the selection too, which would wipe a typed but invalid value
                element.value = formatDateTimeValue(this.pickedDate, this.pickedTime);
            }
        };
        // The value is loaded before the watcher is registered, and Tabler's own parsing of the input's
        // YYYY-MM-DD HH:mm(:ss) value can't be relied on, as not every browser's Date parses that format
        selectPickedDate(this.pickedDate);
        this.$watch('pickedDate', selectPickedDate);
        this.$watch('pickedTime', (value) => {
            if (value !== '' && !isValidTime(value)) return;
            // Kept in the options too, because every later update of the calendar resets the time from there. A
            // cleared time (e.g. of a reset form) resets the time picker to its default, instead of keeping the
            // previous one, which a picked day would take over
            const calendarTime = value ? toCalendarTime(value) : undefined;
            datepicker.calendar.selectedTime = calendarTime;
            if (calendarTime !== datepicker.calendar.context.selectedTime) {
                datepicker.calendar.update({dates: false, month: false, year: false});
            }
        });
        if (dayLimitsOf) {
            const applyDayLimits = ({min = CALENDAR_FIRST_DAY, max = CALENDAR_LAST_DAY}) => {
                // An update re-renders the calendar, which would e.g. drop the knob of the time picker while it's
                // dragged, so the calendar is only updated when its limits do change
                if (min === datepicker.calendar.dateMin && max === datepicker.calendar.dateMax) return;
                datepicker.calendar.dateMin = min;
                datepicker.calendar.dateMax = max;
                datepicker.calendar.update({dates: false, month: false, year: false});
            };
            applyDayLimits(dayLimitsOf());
            this.$watch(dayLimitsOf, applyDayLimits);
        }
    },
});

const upsertMaintenanceWindowForm = (
    maintenanceWindow,
    errorMessages,
    monitorSelectId,
    categorySelectId,
) => ({
    ...upsertForm({
        api: maintenanceWindowApi,
        entity: maintenanceWindow,
        errorMessages,
        pagePath: '/maintenance-windows',
        entityLabel: 'maintenance window',
    }),
    ...dateTimePickerField(),
    // See the same fields on upsertStatusPageForm
    initialMonitors: maintenanceWindow?.monitors || [],
    initialCategories: maintenanceWindow?.categories || [],
    // The integrations accordion expects this; maintenance windows never auto-apply global integrations
    globalIntegrationCount: 0,

    resetState() {
        this.discardEntityLoad();
        this.setEditTarget(maintenanceWindow || null, null);
        this.populateFrom(maintenanceWindow || null);
    },

    populateFrom(source) {
        this.name = source?.name || '';
        this.description = source?.description || null;
        this.type = resolveMaintenanceWindowType(source);
        this.cron = source?.cron || '';
        this.setPickedDateTime(source?.start);
        this.duration = source?.duration || '';
        this.enabled = source?.enabled ?? true;
        this.global = source?.global ?? false;
        this.showOnStatusPages = source?.showOnStatusPages ?? false;
        this.selectedMonitors = source?.monitors || [];
        this.selectedCategories = source?.categories || [];
        this.integrations = source?.integrations || [];
        this.errors = {};
        this.formError = null;

        resetMultiSelect(monitorSelectId, this.selectedMonitors);
        resetMultiSelect(categorySelectId, this.selectedCategories);
    },

    validate() {
        this.errors = {};
        this.formError = null;
        this.validateName();
        this.validateCronPresence();
        this.validateDateTime();
        this.validateDuration();
    },

    // Clears the values of fields that don't belong to the freshly selected type, so we never send
    // non-sense values to the backend and never keep a hidden validation error on an invisible field
    onTypeChange() {
        if (this.type !== MAINTENANCE_WINDOW_TYPES.CRON) {
            this.cron = '';
        }
        if (this.type !== MAINTENANCE_WINDOW_TYPES.SINGLE) {
            this.setPickedDateTime(null);
        }
        if (this.type === MAINTENANCE_WINDOW_TYPES.MANUAL) {
            this.duration = '';
        }
        this.validate();
    },

    validateName() {
        this.errors.name = this.name ? null : this.errorMessages.nameRequired;
    },

    // Synchronous part of the cron validation: clears the error for non-cron windows and flags a blank value
    validateCronPresence() {
        const isMissing = this.type === MAINTENANCE_WINDOW_TYPES.CRON && !this.cron;
        this.errors.cron = isMissing ? this.errorMessages.cronRequired : null;
    },

    // Full cron validation including the server-side format check; runs when the field is left or on submit
    async validateCron() {
        this.validateCronPresence();
        if (this.errors.cron || this.type !== MAINTENANCE_WINDOW_TYPES.CRON) {
            return;
        }
        const valid = await isValidCronExpression(this.cron);
        this.errors.cron = valid ? null : this.errorMessages.cronInvalid;
    },

    // The start of a one-off window, see dateTimePickerField
    validateDateTime() {
        if (this.type !== MAINTENANCE_WINDOW_TYPES.SINGLE) {
            this.errors.start = null;
        } else if (!this.pickedDate || !this.pickedTime) {
            this.errors.start = this.errorMessages.startRequired;
        } else if (!isValidIsoDate(this.pickedDate) || !isValidTime(this.pickedTime)) {
            this.errors.start = this.errorMessages.startInvalid;
        } else {
            this.errors.start = null;
        }
    },

    // Fills the duration input with a predefined ISO-8601 value coming from a quick-select button
    setDuration(value) {
        this.duration = value;
        this.validateDuration();
    },

    validateDuration() {
        if (this.type === MAINTENANCE_WINDOW_TYPES.MANUAL) {
            this.errors.duration = null;
        } else if (!this.duration) {
            this.errors.duration = this.errorMessages.durationRequired;
        } else if (!isValidIsoDuration(this.duration)) {
            this.errors.duration = this.errorMessages.durationInvalid;
        } else {
            this.errors.duration = null;
        }
    },

    async submitForm() {
        this.validate();
        await this.validateCron();
        if (!hasNonNullValue(this.errors)) {
            this.upsert();
        }
    },

    buildRequestBody() {
        const isManual = this.type === MAINTENANCE_WINDOW_TYPES.MANUAL;
        const isCron = this.type === MAINTENANCE_WINDOW_TYPES.CRON;
        const isSingle = this.type === MAINTENANCE_WINDOW_TYPES.SINGLE;
        return {
            name: this.name,
            description: this.description || null,
            enabled: this.enabled,
            global: this.global,
            showOnStatusPages: this.showOnStatusPages,
            cron: isCron ? this.cron : null,
            start: isSingle ? this.pickedDateTimeAsIso() : null,
            duration: isManual ? null : this.duration,
            monitors: this.selectedMonitors,
            categories: this.selectedCategories,
            integrations: this.integrations,
        };
    },
});

// --------- Incidents ---------

const INVESTIGATION_STATUSES = {
    INVESTIGATING: 'INVESTIGATING',
    IDENTIFIED: 'IDENTIFIED',
    RESOLVED: 'RESOLVED',
};

// Adds a note to an incident, or edits (and deletes) one of its notes, which is passed by the timeline in editFrom
const incidentNoteForm = (incidentType, eventId, errorMessages) => ({
    ...dateTimePickerField(),
    incidentType,
    eventId,
    errorMessages,
    isUpdate: false,
    noteId: null,
    status: INVESTIGATION_STATUSES.INVESTIGATING,
    content: '',
    public: false,
    errors: {},
    formError: null,
    isRequestLoading: false,
    isDeleteConfirmationShown: false,

    init() {
        this.resetState();
    },

    resetState() {
        this.populateFrom(null);
    },

    editFrom(note) {
        this.populateFrom(note);
    },

    populateFrom(note) {
        this.isUpdate = !!note;
        this.noteId = note?.id ?? null;
        this.status = note?.status || INVESTIGATION_STATUSES.INVESTIGATING;
        this.content = note?.content || '';
        this.public = note?.public ?? false;
        this.setPickedDateTime(note?.timestamp);
        this.errors = {};
        this.formError = null;
        this.isDeleteConfirmationShown = false;
    },

    validateContent() {
        this.errors.content = this.content.trim() ? null : this.errorMessages.contentRequired;
    },

    // The timestamp is optional, but a partially or wrongly given one is an error, see dateTimePickerField
    validateDateTime() {
        const isEmpty = !this.pickedDate && !this.pickedTime;
        const isValid = isValidIsoDate(this.pickedDate) && isValidTime(this.pickedTime);
        this.errors.timestamp = isEmpty || isValid ? null : this.errorMessages.timestampInvalid;
    },

    validate() {
        this.errors = {};
        this.formError = null;
        this.validateContent();
        this.validateDateTime();
    },

    buildRequestBody() {
        return {
            status: this.status,
            content: this.content,
            timestamp: this.pickedDateTimeAsIso(),
            public: this.public,
        };
    },

    async submitForm() {
        this.validate();
        if (hasNonNullValue(this.errors)) return;
        const url = this.isUpdate
            ? `/api/v2/incidents/notes/${this.noteId}`
            : `/api/v2/incidents/${this.incidentType}/${this.eventId}/notes`;
        try {
            this.isRequestLoading = true;
            const response = await fetch(url, {
                method: this.isUpdate ? 'PATCH' : 'POST',
                headers: jsonContentHeaders,
                body: JSON.stringify(this.buildRequestBody()),
            });
            if (response.ok) {
                window.location.reload();
            } else if (response.status === 400 || response.status === 405) {
                this.formError = (await response.json()).message;
            } else {
                console.error('Error saving the incident note:', response.statusText);
                alert('An error occurred while saving the incident note, refer to the console for more details');
            }
        } catch (error) {
            console.error('Error saving the incident note:', error);
            alert('An error occurred while saving the incident note. Please try again.');
        } finally {
            this.isRequestLoading = false;
        }
    },

    deleteNote() {
        return incidentNoteApi.remove(
            this.noteId,
            () => this.isRequestLoading = true,
            () => window.location.reload(),
            () => this.isRequestLoading = false,
        );
    },
});

// --------- Incidents on the status pages ---------

const STATUS_PAGE_INCIDENTS_MODAL_ID = 'status-page-incidents-modal';
const STATUS_PAGE_CONTENT_ID = 'status-page-content';

// Fills the incidents modal from the template of the given monitor, which lives in the monitor's card. The modal
// remembers which monitor it shows, so it can be refilled after the page refreshed itself
const showStatusPageIncidents = (incidentsOf) => {
    const modal = document.getElementById(STATUS_PAGE_INCIDENTS_MODAL_ID);
    if (!modal) return;
    modal.dataset.incidentsOf = incidentsOf;
    fillStatusPageIncidentsModal(modal);
};

const fillStatusPageIncidentsModal = (modal) => {
    // Matched as plain strings, so the name of a monitor never has to be escaped as a selector
    const template = [...document.querySelectorAll('template[data-incidents-of]')]
        .find(candidate => candidate.dataset.incidentsOf === modal.dataset.incidentsOf);
    // An incident that is no longer in the history keeps the modal as it was, until it's closed
    if (template) {
        modal.querySelector('.modal-content').replaceChildren(template.content.cloneNode(true));
    }
};

// Called after every refresh of the page: an open incidents modal shows the refreshed incidents too
const refreshStatusPageIncidentsModal = () => {
    const modal = document.getElementById(STATUS_PAGE_INCIDENTS_MODAL_ID);
    if (modal?.classList.contains('show')) {
        fillStatusPageIncidentsModal(modal);
    }
};

/**
 * Whether an accordion of a status page is open after a refresh of the page. The server renders the active incidents and
 * the active maintenance open, and the resolved incidents closed, but the visitor's own choice wins, as long as the
 * accordion stays on the page: one that (re)appears starts from its default again, so e.g. a new outage is never hidden
 * by an earlier choice.
 */
const resolveStatusPageAccordionState = ({isOpenByDefault, wasShown, isOpenByUser}) => {
    if (isOpenByUser === null || !wasShown) {
        return {isOpen: isOpenByDefault, isOpenByUser: null};
    }
    return {isOpen: isOpenByUser, isOpenByUser};
};

const statusPageAccordionsOf = (content) => [...content.querySelectorAll('[data-status-page-accordion]')];

// The state is kept as JSON on the refreshed element of the page, which itself is never swapped out
const readStatusPageAccordionsData = (content, name, fallback) => {
    try {
        return JSON.parse(content.dataset[name] ?? 'null') ?? fallback;
    } catch {
        return fallback;
    }
};

// The visitor's choice, by the key of the accordion
const rememberStatusPageAccordionChoice = (event) => {
    const key = event.target?.dataset?.statusPageAccordion;
    const content = event.target?.closest?.(`#${STATUS_PAGE_CONTENT_ID}`);
    if (!key || !content) return;
    const choices = readStatusPageAccordionsData(content, 'statusPageAccordionChoices', {});
    choices[key] = event.type === 'shown.bs.collapse';
    content.dataset.statusPageAccordionChoices = JSON.stringify(choices);
};

document.addEventListener('shown.bs.collapse', rememberStatusPageAccordionChoice);
document.addEventListener('hidden.bs.collapse', rememberStatusPageAccordionChoice);

// Called right before every refresh of the page: the accordions that were there before it
const rememberShownStatusPageAccordions = (content) => {
    const keys = statusPageAccordionsOf(content).map(collapse => collapse.dataset.statusPageAccordion);
    content.dataset.statusPageAccordionsShown = JSON.stringify(keys);
};

// Called after every refresh of the page, on the refreshed element, see resolveStatusPageAccordionState()
const applyStatusPageAccordionsState = (content) => {
    const shownBefore = readStatusPageAccordionsData(content, 'statusPageAccordionsShown', []);
    const choices = readStatusPageAccordionsData(content, 'statusPageAccordionChoices', {});
    // The choices about the accordions that are gone are forgotten
    const keptChoices = {};
    statusPageAccordionsOf(content).forEach(collapse => {
        const key = collapse.dataset.statusPageAccordion;
        const {isOpen, isOpenByUser} = resolveStatusPageAccordionState({
            isOpenByDefault: collapse.classList.contains('show'),
            wasShown: shownBefore.includes(key),
            isOpenByUser: choices[key] ?? null,
        });
        collapse.classList.toggle('show', isOpen);
        const toggle = content.querySelector(`[data-bs-target="#${collapse.id}"]`);
        toggle?.classList.toggle('collapsed', !isOpen);
        toggle?.setAttribute('aria-expanded', String(isOpen));
        if (isOpenByUser !== null) {
            keptChoices[key] = isOpenByUser;
        }
    });
    content.dataset.statusPageAccordionChoices = JSON.stringify(keptChoices);
};

// Exposes helpers and Alpine x-data factories for the Node-based unit tests (see ui/src/jsTest and the :ui:jsTest task)
if (typeof module !== 'undefined' && module.exports) {
    module.exports = {
        // Pure, DOM-free helpers
        initNumberInput,
        MAINTENANCE_WINDOW_TYPES,
        sanitizeTextInput,
        splitWithLimit,
        statusCodeToBadgeClass,
        escapeHtml,
        buildToastMarkup,
        hasNonNullValue,
        bytesToMib,
        toRgbColor,
        hueOf,
        distinctSeriesColor,
        anchorPopupToModal,
        formatChartTimestamp,
        formatSeconds,
        buildIncidentAnnotations,
        buildRestartAnnotations,
        metricsChartTooltip,
        inclusiveRangeEnd,
        MIN_AUTO_REFRESH_SECONDS,
        rangeErrorsOf,
        zoomedMetricsRange,
        rangeDayLimits,
        isValidUrl,
        isValidSlug,
        isValidIsoDuration,
        isoDurationToMillis,
        toDateTimeLocalValue,
        isValidIsoDate,
        isValidTime,
        formatDateTimeValue,
        parseDateTimeValue,
        resolveMaintenanceWindowType,
        createRandomSecret,
        copyToClipboard,
        // Helpers of the category select
        fetchCategories,
        fetchMonitors,
        loadCategoryOptions,
        loadMonitorOptions,
        addSearchHint,
        resetCategorySelect,
        resetMultiSelect,
        // DOM helpers run after the HTMX swaps
        reInitTooltips,
        initSparklines,
        disposeComponents,
        TOOLTIP_DISPOSE_DELAY_MS,
        // Theme preferences
        setTheme,
        setThemeOption,
        appearanceSettings,
        // Alpine x-data component factories
        listQuery,
        pushHeartbeatList,
        LIST_QUERY_CHANGE_EVENT,
        deleteModal,
        redirectTo,
        monitorListItem,
        statusPageListItem,
        maintenanceWindowListItem,
        upsertHttpMonitorForm,
        upsertPushMonitorForm,
        upsertIcmpMonitorForm,
        upsertTcpMonitorForm,
        upsertDnsMonitorForm,
        upsertDockerMonitorForm,
        upsertStatusPageForm,
        upsertMaintenanceWindowForm,
        incidentNoteForm,
        resolveStatusPageAccordionState,
        applyStatusPageAccordionsState,
        rememberStatusPageAccordionChoice,
        rememberShownStatusPageAccordions,
        showStatusPageIncidents,
        refreshStatusPageIncidentsModal,
        INVESTIGATION_STATUSES,
        httpMetricsBlock,
        icmpMetricsBlock,
        tcpMetricsBlock,
        dnsMetricsBlock,
        dockerMetricsBlock,
        pushMetricsBlock,
        METRICS_AUTO_REFRESHED_EVENT,
        rangePicker,
        rangeDraft,
        periodRangeFilter,
        fetchDockerContainers,
        initDockerHostSelect,
        initDockerContainerSelect,
        initProxySelect,
        renderDockerContainerOption,
    };
}
