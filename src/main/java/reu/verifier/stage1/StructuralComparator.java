package reu.verifier.stage1;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;
import spoon.reflect.code.CtBlock;
import spoon.reflect.declaration.CtElement;
import spoon.reflect.meta.RoleHandler;
import spoon.reflect.meta.impl.RoleHandlerHelper;
import spoon.reflect.path.CtRole;

/**
 * Structural equality of two Spoon models, driven by Spoon's metamodel.
 *
 * <p>Spoon's own {@code equals} skips some attributes that change behavior, for example whether a
 * {@code switch} case uses {@code ->} or {@code :} (fall-through). This comparator instead visits
 * every role the metamodel defines for each element class, so a newly added attribute is compared
 * by default. Skipped are only: roles that cannot affect behavior ({@link #IGNORED_ROLES}); roles
 * that are views of another role (they have a super-role, which is compared); derived properties
 * ({@link #DERIVED_PROPERTIES}); and whether a block was written with braces.
 *
 * <p>Anything the comparator cannot compare is reported as a difference, never as equal.
 */
final class StructuralComparator {

  /** Roles with no effect on behavior: source positions, comments, and literal spelling. */
  static final Set<CtRole> IGNORED_ROLES =
      Set.of(
          CtRole.POSITION,
          CtRole.COMMENT,
          CtRole.COMMENT_CONTENT,
          CtRole.COMMENT_TAG,
          CtRole.COMMENT_TYPE,
          CtRole.DOCUMENTATION_TYPE,
          CtRole.DOCUMENTATION_TYPE_REALNAME,
          CtRole.JAVADOC_TAG_VALUE,
          // 0x10 and 16 are the same value; the value itself is compared under VALUE.
          CtRole.LITERAL_BASE,
          // Points to the enclosing (unnamed) module, i.e. back up the tree.
          CtRole.DECLARED_MODULE,
          CtRole.DECLARED_MODULE_REF);

  /**
   * {@code Concept:ROLE} pairs that Spoon's metamodel marks as derived: computed from other
   * properties (already compared) or from JDK classes (e.g. the supertypes of a type reference).
   * Comparing them adds nothing and can recurse without end, so they are skipped. The list is a
   * resource because building Spoon's metamodel at run time costs over a second; {@code
   * DerivedPropertiesTest} keeps it in step with the metamodel.
   */
  static final Set<String> DERIVED_PROPERTIES = loadDerivedProperties();

  private static final int MAX_DEPTH = 4_000;

  private StructuralComparator() {}

  private static Set<String> loadDerivedProperties() {
    String resource = "derived-properties.txt";
    try (InputStream in = StructuralComparator.class.getResourceAsStream(resource)) {
      if (in == null) {
        throw new IllegalStateException("missing resource " + resource);
      }
      Set<String> properties = new HashSet<>();
      for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
        String entry = line.strip();
        if (!entry.isEmpty() && !entry.startsWith("#")) {
          properties.add(entry);
        }
      }
      return Set.copyOf(properties);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** {@code CtTypeReferenceImpl} has concept {@code CtTypeReference}. */
  static String conceptName(Class<?> elementClass) {
    String name = elementClass.getSimpleName();
    return name.endsWith("Impl") ? name.substring(0, name.length() - 4) : name;
  }

  private static boolean skipped(CtElement element, CtRole role) {
    if (IGNORED_ROLES.contains(role) || role.getSuperRole() != null) {
      return true;
    }
    // Braces around a single statement ("if (c) x();" vs "if (c) { x(); }") have no effect.
    // Elsewhere implicitness can matter (e.g. an unresolved "f" vs "this.f"), so it is compared.
    if (role == CtRole.IS_IMPLICIT && element instanceof CtBlock<?>) {
      return true;
    }
    return DERIVED_PROPERTIES.contains(conceptName(element.getClass()) + ":" + role.name());
  }

  /** Empty if equal; otherwise a short description of the first difference found. */
  static Optional<String> firstDifference(CtElement left, CtElement right) {
    Walk walk = new Walk();
    walk.compareElements(left, right, 0);
    return Optional.ofNullable(walk.difference);
  }

  private static final class Walk {
    private final List<String> path = new ArrayList<>();
    private @Nullable String difference;

    private boolean compareElements(
        @Nullable CtElement left, @Nullable CtElement right, int depth) {
      if (left == right) {
        return true;
      }
      if (left == null || right == null) {
        return differ("one side is missing");
      }
      if (left.getClass() != right.getClass()) {
        return differ(left.getClass().getSimpleName() + " vs " + right.getClass().getSimpleName());
      }
      if (depth > MAX_DEPTH) {
        return differ("model too deep to compare");
      }
      for (RoleHandler handler : RoleHandlerHelper.getRoleHandlers(left.getClass())) {
        CtRole role = handler.getRole();
        if (skipped(left, role)) {
          continue;
        }
        @Nullable Object leftValue;
        @Nullable Object rightValue;
        try {
          leftValue = handler.getValue(left);
          rightValue = handler.getValue(right);
        } catch (RuntimeException e) {
          path.add(role.name());
          return differ("cannot read role: " + e.getClass().getSimpleName());
        }
        path.add(role.name());
        boolean same = compareValues(leftValue, rightValue, depth + 1);
        if (!same) {
          return false;
        }
        path.remove(path.size() - 1);
      }
      return true;
    }

    private boolean compareValues(@Nullable Object left, @Nullable Object right, int depth) {
      if (left == null || right == null) {
        return left == right || differ("value missing on one side");
      }
      if (left instanceof CtElement l && right instanceof CtElement r) {
        return compareElements(l, r, depth);
      }
      if (left instanceof Map<?, ?> l && right instanceof Map<?, ?> r) {
        return compareMaps(l, r, depth);
      }
      if (left instanceof Collection<?> l && right instanceof Collection<?> r) {
        return compareCollections(l, r, depth);
      }
      return compareLeaves(left, right);
    }

    private boolean compareMaps(Map<?, ?> left, Map<?, ?> right, int depth) {
      if (!left.keySet().equals(right.keySet())) {
        return differ("keys " + left.keySet() + " vs " + right.keySet());
      }
      for (Map.Entry<?, ?> entry : left.entrySet()) {
        Object key = entry.getKey();
        if (key == null) {
          return differ("null map key");
        }
        path.add(String.valueOf(key));
        if (!compareValues(entry.getValue(), right.get(key), depth + 1)) {
          return false;
        }
        path.remove(path.size() - 1);
      }
      return true;
    }

    private boolean compareCollections(Collection<?> left, Collection<?> right, int depth) {
      if (left.size() != right.size()) {
        return differ("size " + left.size() + " vs " + right.size());
      }
      boolean leaves =
          left.stream().noneMatch(StructuralComparator::isStructured)
              && right.stream().noneMatch(StructuralComparator::isStructured);
      if (leaves && left instanceof Set<?> && right instanceof Set<?>) {
        // e.g. modifier sets: order carries no meaning.
        return left.equals(right) || differ(left + " vs " + right);
      }
      // Element collections are compared in order; for sets this is stricter than needed.
      Iterator<?> l = left.iterator();
      Iterator<?> r = right.iterator();
      int index = 0;
      while (l.hasNext()) {
        path.add("[" + index++ + "]");
        if (!compareValues(l.next(), r.next(), depth + 1)) {
          return false;
        }
        path.remove(path.size() - 1);
      }
      return true;
    }

    private boolean compareLeaves(Object left, Object right) {
      if (left.getClass() != right.getClass()) {
        return differ(left.getClass().getSimpleName() + " vs " + right.getClass().getSimpleName());
      }
      if (!hasValueEquality(left.getClass())) {
        return differ("cannot compare values of " + left.getClass().getName());
      }
      return Objects.equals(left, right) || differ(left + " vs " + right);
    }

    private boolean differ(String what) {
      difference = String.join("/", path) + ": " + what;
      return false;
    }
  }

  private static boolean isStructured(@Nullable Object value) {
    return value instanceof CtElement
        || value instanceof Collection<?>
        || value instanceof Map<?, ?>;
  }

  private static boolean hasValueEquality(Class<?> type) {
    try {
      return type.getMethod("equals", Object.class).getDeclaringClass() != Object.class;
    } catch (NoSuchMethodException e) {
      return false;
    }
  }
}
