package de.subhransu.openrouter.springai.autoconfigure;

import org.jspecify.annotations.Nullable;
import de.subhransu.openrouter.springai.chat.OpenRouterToolExecutionExceptionProcessor;
import de.subhransu.openrouter.springai.chat.OpenRouterToolFailurePolicy;
import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.springframework.aop.scope.ScopedObject;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.tool.execution.ToolExecutionExceptionProcessor;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanFactoryUtils;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;

final class OpenRouterToolCallingManagerGuard implements BeanPostProcessor, SmartInitializingSingleton {

	private static final String SPRING_TOOL_CALLING_AUTO_CONFIGURATION = "org.springframework.ai.model.tool.autoconfigure.ToolCallingAutoConfiguration";

	private final ConfigurableListableBeanFactory beanFactory;

	private final Set<ToolExecutionExceptionProcessor> singletonDeclaredProcessors = Collections
		.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));

	private final ReferenceQueue<ToolExecutionExceptionProcessor> transientProcessorQueue = new ReferenceQueue<>();

	private final Set<IdentityWeakReference<ToolExecutionExceptionProcessor>> transientDeclaredProcessors = new HashSet<>();

	private volatile boolean singletonsValidated;

	OpenRouterToolCallingManagerGuard(ConfigurableListableBeanFactory beanFactory) {
		this.beanFactory = beanFactory;
	}

	@Override
	public Object postProcessAfterInitialization(Object bean, String beanName) {
		if (bean instanceof ToolExecutionExceptionProcessor processor) {
			rememberProcessor(beanName, processor);
		}
		if (bean instanceof ToolCallingManager manager && !(bean instanceof ScopedObject)
				&& (this.singletonsValidated || !this.beanFactory.isSingleton(beanName))
				&& isCustomManager(this.beanFactory, beanName)) {
			validate(manager);
		}
		return bean;
	}

	@Override
	public void afterSingletonsInstantiated() {
		this.singletonDeclaredProcessors
			.addAll(this.beanFactory.getBeansOfType(ToolExecutionExceptionProcessor.class, false, false).values());
		validateCustomManagers(this.beanFactory);
		// Ancestors are only read. A post-processor applies to the container that
		// registers it, so registering one in a parent would also act on the parent's
		// other children, including those that opted out.
		for (ConfigurableListableBeanFactory ancestor : unguardedAncestors()) {
			rejectNonSingletonManagers(ancestor);
			validateCustomManagers(ancestor);
		}
		this.singletonsValidated = true;
	}

	private static void rejectNonSingletonManagers(ConfigurableListableBeanFactory ancestor) {
		for (String name : ancestor.getBeanNamesForType(ToolCallingManager.class, true, false)) {
			if (isCustomManager(ancestor, name) && !isSingletonWithoutCreating(ancestor, name)) {
				throw nonSingletonAncestorManager(name);
			}
		}
	}

	private static boolean isSingletonWithoutCreating(ConfigurableListableBeanFactory factory, String name) {
		String beanName = BeanFactoryUtils.transformedBeanName(name);
		if (factory.containsSingleton(beanName)) {
			return factory.isSingleton(beanName);
		}
		return !factory.containsBeanDefinition(beanName) || factory.getMergedBeanDefinition(beanName).isSingleton();
	}

	private void validateCustomManagers(ConfigurableListableBeanFactory factory) {
		factory.getBeansOfType(ToolCallingManager.class, false, false).forEach((name, manager) -> {
			if (!(manager instanceof ScopedObject) && isCustomManager(factory, name)) {
				validate(manager);
			}
		});
	}

	private List<ConfigurableListableBeanFactory> unguardedAncestors() {
		List<ConfigurableListableBeanFactory> ancestors = new ArrayList<>();
		BeanFactory parent = this.beanFactory.getParentBeanFactory();
		while (parent instanceof ConfigurableListableBeanFactory ancestor
				&& ancestor.getBeanNamesForType(OpenRouterToolCallingManagerGuard.class, false, false).length == 0) {
			ancestors.add(ancestor);
			parent = ancestor.getParentBeanFactory();
		}
		return ancestors;
	}

	private void rememberProcessor(String beanName, ToolExecutionExceptionProcessor processor) {
		if (this.beanFactory.isSingleton(beanName)) {
			this.singletonDeclaredProcessors.add(processor);
			return;
		}
		synchronized (this.transientDeclaredProcessors) {
			purgeCollectedProcessors();
			this.transientDeclaredProcessors.add(new IdentityWeakReference<>(processor, this.transientProcessorQueue));
		}
	}

	private static boolean isCustomManager(ConfigurableListableBeanFactory factory, String beanName) {
		if (!factory.containsBeanDefinition(beanName)) {
			return true;
		}
		BeanDefinition definition = factory.getBeanDefinition(beanName);
		return !SPRING_TOOL_CALLING_AUTO_CONFIGURATION.equals(definition.getFactoryBeanName());
	}

	private void validate(ToolCallingManager manager) {
		if (!(manager instanceof OpenRouterToolFailurePolicy policy)) {
			throw missingPolicy(manager);
		}
		ToolExecutionExceptionProcessor actualProcessor = policy.toolExecutionExceptionProcessor();
		if (actualProcessor == null || !(actualProcessor instanceof OpenRouterToolExecutionExceptionProcessor
				|| isDeclaredProcessor(actualProcessor))) {
			throw undeclaredProcessor(manager);
		}
	}

	private boolean isDeclaredProcessor(ToolExecutionExceptionProcessor processor) {
		if (this.singletonDeclaredProcessors.contains(processor)) {
			return true;
		}
		synchronized (this.transientDeclaredProcessors) {
			purgeCollectedProcessors();
			if (this.transientDeclaredProcessors.contains(new IdentityWeakReference<>(processor))) {
				return true;
			}
		}
		return isHierarchySingleton(processor);
	}

	// The guard looks for this exact processor instance.
	@SuppressWarnings("ReferenceEquality")
	private boolean isHierarchySingleton(ToolExecutionExceptionProcessor processor) {
		BeanFactory factory = this.beanFactory;
		while (factory instanceof ConfigurableListableBeanFactory listableFactory) {
			for (String name : listableFactory.getBeanNamesForType(ToolExecutionExceptionProcessor.class, false,
					false)) {
				String singletonName = BeanFactoryUtils.transformedBeanName(name);
				if (listableFactory.containsSingleton(singletonName)
						&& listableFactory.getSingleton(singletonName) == processor) {
					return true;
				}
			}
			factory = listableFactory.getParentBeanFactory();
		}
		return false;
	}

	private void purgeCollectedProcessors() {
		Reference<? extends ToolExecutionExceptionProcessor> reference;
		while ((reference = this.transientProcessorQueue.poll()) != null) {
			this.transientDeclaredProcessors.remove(reference);
		}
	}

	private static IllegalStateException missingPolicy(ToolCallingManager manager) {
		return new IllegalStateException("Custom ToolCallingManager " + manager.getClass().getName()
				+ " does not declare a provider-visible tool failure policy. Build it with "
				+ "OpenRouterToolCallingManagers.withFailurePolicy(...), implement OpenRouterToolFailurePolicy, or "
				+ "explicitly set spring.ai.openrouter.chat.allow-unsafe-tool-failure-results=true after auditing its "
				+ "behavior.");
	}

	private static IllegalStateException nonSingletonAncestorManager(String beanName) {
		return new IllegalStateException("Custom ToolCallingManager bean '" + beanName
				+ "' in a parent application context is not a singleton, so this context cannot check the instances "
				+ "the parent creates later. Declare it as a singleton, or explicitly set "
				+ "spring.ai.openrouter.chat.allow-unsafe-tool-failure-results=true in this context after auditing its "
				+ "behavior.");
	}

	private static IllegalStateException undeclaredProcessor(ToolCallingManager manager) {
		return new IllegalStateException("Custom ToolCallingManager " + manager.getClass().getName()
				+ " uses a ToolExecutionExceptionProcessor that is not an application-declared bean or an "
				+ "OpenRouterToolExecutionExceptionProcessor. Declare the processor as a bean and pass that bean to "
				+ "the manager, or explicitly set spring.ai.openrouter.chat.allow-unsafe-tool-failure-results=true "
				+ "after auditing its behavior.");
	}

	private static final class IdentityWeakReference<T> extends WeakReference<T> {

		private final int identityHashCode;

		IdentityWeakReference(T referent) {
			super(referent);
			this.identityHashCode = System.identityHashCode(referent);
		}

		IdentityWeakReference(T referent, ReferenceQueue<T> queue) {
			super(referent, queue);
			this.identityHashCode = System.identityHashCode(referent);
		}

		// Identity is the equality of an identity reference.
		@SuppressWarnings("ReferenceEquality")
		@Override
		public boolean equals(@Nullable Object other) {
			return this == other
					|| other instanceof IdentityWeakReference<?> reference && get() != null && get() == reference.get();
		}

		@Override
		public int hashCode() {
			return this.identityHashCode;
		}

	}

}
