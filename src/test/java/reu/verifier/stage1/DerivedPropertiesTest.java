package reu.verifier.stage1;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import spoon.metamodel.Metamodel;
import spoon.metamodel.MetamodelConcept;
import spoon.metamodel.MetamodelProperty;

/**
 * The comparator's list of skipped derived properties must match Spoon's metamodel exactly, except
 * for the declared types of a compilation unit, which are derived but are the code being compared.
 * If a Spoon upgrade changes the metamodel, this test fails and the list must be regenerated.
 */
class DerivedPropertiesTest {

  private static final Set<String> COMPARED_DESPITE_BEING_DERIVED =
      Set.of("CtCompilationUnit:DECLARED_TYPE");

  @Test
  void listMatchesSpoonMetamodel() {
    Set<String> fromMetamodel = new TreeSet<>();
    for (MetamodelConcept concept : Metamodel.getInstance().getConcepts()) {
      for (MetamodelProperty property : concept.getProperties()) {
        if (property.isDerived()) {
          fromMetamodel.add(concept.getName() + ":" + property.getRole().name());
        }
      }
    }
    fromMetamodel.removeAll(COMPARED_DESPITE_BEING_DERIVED);

    assertThat(new TreeSet<>(StructuralComparator.DERIVED_PROPERTIES)).isEqualTo(fromMetamodel);
  }

  @Test
  void conceptNamesStripImplSuffix() {
    assertThat(
            StructuralComparator.conceptName(
                spoon.support.reflect.reference.CtTypeReferenceImpl.class))
        .isEqualTo("CtTypeReference");
  }
}
