import {
  ArrowDownLeft,
  Baby,
  Briefcase,
  Car,
  Coffee,
  CreditCard,
  Dumbbell,
  Fuel,
  Gamepad2,
  Gift,
  GraduationCap,
  HeartPulse,
  Home,
  Laptop,
  MoreHorizontal,
  PawPrint,
  Plane,
  Receipt,
  Repeat,
  Scissors,
  Shirt,
  ShoppingBag,
  Sparkles,
  Target,
  Utensils,
  Wrench,
} from 'lucide-react';
import { categoryColorVar } from '../domain/categories';
import type { CategoryKey } from '../domain/models';

export function CategoryIconGlyph({ categoryKey, size = 18 }: { categoryKey: CategoryKey; size?: number }) {
  switch (categoryKey) {
    case 'moradia': return <Home size={size} aria-hidden="true" />;
    case 'educacao': return <GraduationCap size={size} aria-hidden="true" />;
    case 'assinaturas_fixas': return <Repeat size={size} aria-hidden="true" />;
    case 'alimentacao': return <Utensils size={size} aria-hidden="true" />;
    case 'transporte': return <Car size={size} aria-hidden="true" />;
    case 'saude': return <HeartPulse size={size} aria-hidden="true" />;
    case 'academia': return <Dumbbell size={size} aria-hidden="true" />;
    case 'trabalho': return <Briefcase size={size} aria-hidden="true" />;
    case 'lazer': return <Sparkles size={size} aria-hidden="true" />;
    case 'cafe': return <Coffee size={size} aria-hidden="true" />;
    case 'jogos': return <Gamepad2 size={size} aria-hidden="true" />;
    case 'compras': return <ShoppingBag size={size} aria-hidden="true" />;
    case 'pet': return <PawPrint size={size} aria-hidden="true" />;
    case 'veiculo': return <Car size={size} aria-hidden="true" />;
    case 'combustivel': return <Fuel size={size} aria-hidden="true" />;
    case 'familia': return <Baby size={size} aria-hidden="true" />;
    case 'viagem': return <Plane size={size} aria-hidden="true" />;
    case 'beleza': return <Scissors size={size} aria-hidden="true" />;
    case 'presentes': return <Gift size={size} aria-hidden="true" />;
    case 'roupas': return <Shirt size={size} aria-hidden="true" />;
    case 'tecnologia': return <Laptop size={size} aria-hidden="true" />;
    case 'impostos': return <Receipt size={size} aria-hidden="true" />;
    case 'manutencao': return <Wrench size={size} aria-hidden="true" />;
    case 'meta': return <Target size={size} aria-hidden="true" />;
    case 'receita': return <ArrowDownLeft size={size} aria-hidden="true" />;
    default: return <MoreHorizontal size={size} aria-hidden="true" />;
  }
}

export function CategoryBadge({ categoryKey, size = 38 }: { categoryKey: CategoryKey; size?: number }) {
  const color = categoryColorVar(categoryKey);
  return (
    <span
      aria-hidden="true"
      style={{
        width: size,
        height: size,
        borderRadius: Math.round(size * 0.32),
        background: `color-mix(in srgb, ${color} 15%, transparent)`,
        color,
        display: 'inline-flex',
        alignItems: 'center',
        justifyContent: 'center',
        flexShrink: 0,
      }}
    >
      <CategoryIconGlyph categoryKey={categoryKey} size={Math.round(size * 0.48)} />
    </span>
  );
}

export function CardIconGlyph({ size = 18 }: { size?: number }) {
  return <CreditCard size={size} aria-hidden="true" />;
}
