import com.eelam.tototwende.buildlogic.CheckContractUpstreamTask
import com.eelam.tototwende.buildlogic.DEFAULT_CONTRACT_SOURCE
import com.eelam.tototwende.buildlogic.PinContractTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.register

/** Root project only: pinContract and checkContractUpstream (see ContractTasks.kt). */
class ContractConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            check(this == rootProject) { "tototwende.contract is applied to the root project only" }
            val contracts = layout.projectDirectory.dir("contracts")
            val source = providers.gradleProperty("contractSource")
                .orElse(layout.projectDirectory.file(DEFAULT_CONTRACT_SOURCE).asFile.path)

            tasks.register<PinContractTask>("pinContract") {
                group = "contract"
                description = "Copies tototwende-web's api-v1.yaml into contracts/ and rewrites contract.lock."
                contractsDir.set(contracts)
                this.source.set(source)
                sourceRef.set(providers.gradleProperty("contractRef"))
            }
            tasks.register<CheckContractUpstreamTask>("checkContractUpstream") {
                group = "contract"
                description = "Reports whether tototwende-web's contract has moved past the pin."
                mustRunAfter("pinContract")
                contractsDir.set(contracts)
                this.source.set(source)
                strict.set(providers.gradleProperty("contractStrict").map { it.toBoolean() }.orElse(false))
            }
        }
    }
}
