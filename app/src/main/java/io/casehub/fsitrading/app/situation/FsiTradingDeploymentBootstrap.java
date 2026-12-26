package io.casehub.fsitrading.app.situation;

import io.casehub.desiredstate.api.CompilationResult;
import io.casehub.desiredstate.api.Dependency;
import io.casehub.desiredstate.api.DesiredNode;
import io.casehub.desiredstate.api.DesiredStateGraphFactory;
import io.casehub.desiredstate.api.HumanGating;
import io.casehub.desiredstate.api.NodeId;
import io.casehub.desiredstate.runtime.LifecycleManager;
import io.casehub.ops.api.deployment.DeploymentGoals;
import io.casehub.ops.api.deployment.DeploymentNodeSpec;
import io.casehub.ops.api.deployment.GoalEntry;
import io.casehub.ops.api.deployment.PoolNodeSpec;
import io.casehub.ops.deployment.DeploymentGoalLoader;
import io.casehub.platform.api.identity.TenancyConstants;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@ApplicationScoped
public class FsiTradingDeploymentBootstrap {

    private static final Logger log = Logger.getLogger(FsiTradingDeploymentBootstrap.class);

    @Inject
    DeploymentGoalLoader goalLoader;

    @Inject
    DesiredStateGraphFactory graphFactory;

    @Inject
    LifecycleManager lifecycleManager;

    void onStart(@Observes StartupEvent ev) {
        var goals = goalLoader.load("casehub-deployment.yaml");

        String tenancyId = TenancyConstants.DEFAULT_TENANT_ID;

        var result = compileGoals(goals);
        lifecycleManager.start(tenancyId, result);

        if (result instanceof CompilationResult.SingleGraph single) {
            log.infof("fsitrading deployment started: tenancy=%s, nodes=%d, adaptations=%d",
                      tenancyId, single.graph().nodes().size(), goals.adaptations().size());
        }
    }

    private CompilationResult compileGoals(DeploymentGoals goals) {
        List<DesiredNode> nodes = new ArrayList<>();
        List<Dependency>  deps  = new ArrayList<>();
        compileEntries(goals.agents(), nodes, deps);
        compileEntries(goals.channels(), nodes, deps);
        compileEntries(goals.caseTypes(), nodes, deps);
        compileEntries(goals.trust(), nodes, deps);
        compileEntries(goals.endpoints(), nodes, deps);
        compileEntries(goals.detections(), nodes, deps);
        compilePoolEntries(goals.pools(), nodes, deps);
        compileEntries(goals.applications(), nodes, deps);
        return CompilationResult.single(graphFactory.of(nodes, deps));
    }

    private <S extends DeploymentNodeSpec> void compileEntries(
            List<GoalEntry<S>> entries, List<DesiredNode> nodes, List<Dependency> deps) {
        for (var entry : entries) {
            var spec = entry.spec();
            nodes.add(new DesiredNode(NodeId.of(spec.nodeId()), spec, HumanGating.NONE));
            for (String dep : entry.dependsOn()) {
                deps.add(new Dependency(NodeId.of(spec.nodeId()), NodeId.of(dep)));
            }
        }
    }

    private void compilePoolEntries(List<GoalEntry<PoolNodeSpec>> entries,
                                    List<DesiredNode> nodes, List<Dependency> deps) {
        for (var entry : entries) {
            var spec   = entry.spec();
            var poolId = NodeId.of(spec.nodeId());
            var appId  = NodeId.of(spec.applicationId());
            nodes.add(new DesiredNode(poolId, spec, HumanGating.NONE));
            deps.add(new Dependency(poolId, appId));
            for (String dep : entry.dependsOn()) {
                deps.add(new Dependency(poolId, NodeId.of(dep)));
            }
        }
    }
}
