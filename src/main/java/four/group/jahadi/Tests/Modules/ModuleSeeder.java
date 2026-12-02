package four.group.jahadi.Tests.Modules;

import four.group.jahadi.Models.Module;
import four.group.jahadi.Repository.ModuleRepository;
import four.group.jahadi.Service.Area.DentalService;
import four.group.jahadi.Tests.Modules.SubModules.ParaClinic;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ModuleSeeder {

    public static Map<String, String> tabIcons = new HashMap<>(){{
        put("آزمایشگاه", "icon-laboratory");
        put("غربالگری", "icon-health-1");
        put("متخصص ها", "icon-doctor-1");
        put("پزشک", "icon-advice");
        put("توان بخشی", "icon-disability");
        put("پاراکلینیک", "icon-injection-1");
    }};
    public static HashMap<String, ObjectId> moduleIds;
    public static ModuleRepository moduleRepository;
    private static final List<Module> newItems = new ArrayList<>();

    public static void addModule(Module module) {
        Module sameModuleItr = moduleRepository.findByName(module.getName());
        ObjectId moduleId = module.getId();
        if(sameModuleItr != null) {
            moduleId = sameModuleItr.getId();
            module.setId(moduleId);
        }
        newItems.add(module);
        moduleIds.put(module.getName(), moduleId);
    }

    public static void seed(ModuleRepository moduleRepository) {

        ModuleSeeder.moduleRepository = moduleRepository;
        List<Module> all = moduleRepository.findAll();
        newItems.clear();
        moduleIds = new HashMap<>();

        addModule(ParaClinic.seed());

        for (Module module : DoctorSeeder.seed())
            addModule(module);

        for(Module module : ExpertiseSeeder.seed())
            addModule(module);

        for (Module module : EmpowermentSeeder.seed()) {
            addModule(module);
        }

        for (Module module : GharbalgariSeeder.seed())
            addModule(module);

        for (Module module : ExperimentTab.seed())
            addModule(module);

        addModule(Physiotherapy.seed());

        for (Module definition : all) {
            if ("DENTAL".equals(definition.getKind()) || "DENTAL_SCREENING".equals(definition.getSemanticKey()))
                newItems.add(definition);
        }
        moduleRepository.deleteAll(all);
        moduleRepository.saveAll(newItems);
    }

}
