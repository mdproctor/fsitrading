import {
  page, dockWorkbench, hostPanel, split, dataTable,
  metricGrid, metric, lookup, grid, at,
} from "@casehubio/pages-ui";
import { eventTimeline, badge } from "@casehubio/pages-ui/dist/dsl/builders.js";
import { fetchSource, dataSetId } from "@casehubio/pages-data";
import { createRestLayoutStore } from "@casehubio/pages-runtime";
import type { DataSourceBinding } from "@casehubio/pages-data";
import type { DockPanelConfig } from "@casehubio/pages-ui";

const incidentsSource = fetchSource("/api/incidents");
const incidentSeveritySource = fetchSource("/api/incidents/summary/severity");
const incidentStatusSource = fetchSource("/api/incidents/summary/status");
const strategiesSource = fetchSource("/api/strategies");

const incidentDashboard: DockPanelConfig = {
  key: "incident-dashboard",
  label: "Incidents",
  icon: "alert",
  defaultOpen: true,
  zone: "top",
  content: split("vertical", [
    metricGrid({ direction: "row" },
      metric({ lookup: lookup("incident-severity"), subtype: "card" }),
    ),
    eventTimeline({
      lookup: lookup("incidents"),
      strategyKey: "chronological",
    }),
  ]),
};

const cases: DockPanelConfig = {
  key: "cases",
  label: "Cases",
  icon: "folder",
  defaultOpen: true,
  fixed: true,
  content: hostPanel("case-explorer"),
};

const strategies: DockPanelConfig = {
  key: "strategies",
  label: "Strategies",
  icon: "list",
  defaultOpen: true,
  content: dataTable({
    lookup: lookup("strategies"),
  }),
};

const approvals: DockPanelConfig = {
  key: "approvals",
  label: "Approvals",
  icon: "inbox",
  defaultOpen: true,
  content: hostPanel("work-item-inbox"),
};

const workItemDetail: DockPanelConfig = {
  key: "work-item-detail",
  label: "Work Item Detail",
  icon: "document",
  defaultOpen: true,
  content: hostPanel("work-item-detail"),
};

const slaCountdown: DockPanelConfig = {
  key: "sla",
  label: "SLA Status",
  icon: "clock",
  defaultOpen: true,
  content: hostPanel("sla-indicator"),
};

const responseChannel: DockPanelConfig = {
  key: "response-channel",
  label: "Response Channel",
  icon: "conversation",
  defaultOpen: false,
  content: hostPanel("channel-activity"),
};

const incidentTimeline: DockPanelConfig = {
  key: "incident-timeline",
  label: "Timeline",
  icon: "timeline",
  defaultOpen: true,
  content: hostPanel("agency-timeline"),
};

const slaPolicy: DockPanelConfig = {
  key: "sla-policy",
  label: "SLA Policy",
  icon: "settings",
  defaultOpen: false,
  content: hostPanel("sla-breach-policy"),
};

const approvalGate: DockPanelConfig = {
  key: "approval-gate",
  label: "Approval Gate",
  icon: "shield",
  defaultOpen: false,
  content: hostPanel("approval-gate"),
};

const notifications: DockPanelConfig = {
  key: "notifications",
  label: "Notifications",
  icon: "bell",
  defaultOpen: true,
  content: hostPanel("notification-inbox"),
};

const playbookViewer: DockPanelConfig = {
  key: "playbook-viewer",
  label: "Playbook",
  icon: "timeline",
  defaultOpen: true,
  content: hostPanel("pages-step-viewer"),
};

const playbookConfig: DockPanelConfig = {
  key: "playbook-config",
  label: "Playbook Config",
  icon: "settings",
  defaultOpen: false,
  content: hostPanel("pages-step-wizard"),
};

const similarIncidents: DockPanelConfig = {
  key: "similar-incidents",
  label: "Similar Incidents",
  icon: "search",
  defaultOpen: false,
  content: hostPanel("similarity-panel", { endpoint: "/api/incidents/similar" }),
};

const compliance: DockPanelConfig = {
  key: "compliance",
  label: "Compliance",
  icon: "shield",
  defaultOpen: true,
  content: hostPanel("compliance-summary", { endpoint: "/api/compliance/status" }),
};

const gdprErasure: DockPanelConfig = {
  key: "gdpr-erasure",
  label: "GDPR Erasure",
  icon: "lock",
  defaultOpen: false,
  content: hostPanel("gdpr-erasure-action", { endpoint: "/api/gdpr/erase" }),
};

const audit: DockPanelConfig = {
  key: "audit",
  label: "Audit Trail",
  icon: "document",
  defaultOpen: false,
  content: hostPanel("audit-trail-viewer"),
};

const narrativeTimeline: DockPanelConfig = {
  key: "narrative",
  label: "Decision Narrative",
  icon: "book",
  defaultOpen: true,
  content: hostPanel("narrative-timeline", { endpoint: "/api/narrative" }),
};

const orchestration: DockPanelConfig = {
  key: "orchestration",
  label: "Orchestration",
  icon: "grid",
  defaultOpen: false,
  content: hostPanel("orchestration-workbench"),
};

const htnDiagram: DockPanelConfig = {
  key: "htn-diagram",
  label: "Response Plan",
  icon: "timeline",
  defaultOpen: false,
  content: hostPanel("htn-diagram"),
};

const conversationViewer: DockPanelConfig = {
  key: "conversation-viewer",
  label: "Deliberation Flow",
  icon: "conversation",
  defaultOpen: false,
  content: hostPanel("conversation-viewer"),
};

const routingRationale: DockPanelConfig = {
  key: "routing-rationale",
  label: "Routing Rationale",
  icon: "route",
  defaultOpen: false,
  content: hostPanel("routing-rationale"),
};

const incidentCountBadge = badge({
  lookup: lookup("incident-status"),
  field: "totalActive",
  colorMap: { "0": "green", "default": "red" },
});

const slaStatusBadge = badge({
  lookup: lookup("incident-status"),
  field: "slaStatus",
  colorMap: { OK: "green", WARNING: "yellow", BREACHED: "red" },
});

const layoutStore = createRestLayoutStore("/api/layout");

const datasets: DataSourceBinding[] = [
  { id: dataSetId("incidents"), source: incidentsSource, refreshTime: "10s" },
  { id: dataSetId("incident-severity"), source: incidentSeveritySource, refreshTime: "10s" },
  { id: dataSetId("incident-status"), source: incidentStatusSource, refreshTime: "10s" },
  { id: dataSetId("strategies"), source: strategiesSource },
];

export const opsCentrePage = page("Ops Centre",
  dockWorkbench({
    storageKey: "ops-centre",
    centre: [grid(12,
      at(0, 0, 12, 5, split("vertical", [
        metricGrid({ direction: "row" },
          metric({ lookup: lookup("incident-severity"), subtype: "card" }),
        ),
        eventTimeline({
          lookup: lookup("incidents"),
          strategyKey: "chronological",
        }),
      ])),
    )],
    left: {
      zones: 2,
      panels: [cases, strategies],
    },
    right: {
      zones: 2,
      panels: [approvals, workItemDetail, slaCountdown, playbookViewer, responseChannel, similarIncidents, narrativeTimeline, routingRationale],
    },
    bottom: {
      zones: 2,
      panels: [incidentTimeline, slaPolicy, approvalGate, playbookConfig, notifications, compliance, audit, gdprErasure, orchestration, htnDiagram, conversationViewer],
    },
    statusBar: split("horizontal", [incidentCountBadge, slaStatusBadge]),
  }),
  {
    datasets,
    save: { layoutStore, storageKey: "ops-centre" },
  },
);
